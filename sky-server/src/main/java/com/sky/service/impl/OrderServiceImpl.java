package com.sky.service.impl;


import com.alibaba.fastjson.JSON;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.OrdersCancelDTO;
import com.sky.dto.OrdersConfirmDTO;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.dto.OrdersPaymentDTO;
import com.sky.dto.OrdersRejectionDTO;
import com.sky.dto.OrdersSubmitDTO;
import com.sky.entity.AddressBook;
import com.sky.entity.OrderDetail;
import com.sky.entity.Orders;
import com.sky.entity.ShoppingCart;
import com.sky.exception.AddressBookBusinessException;
import com.sky.exception.OrderBusinessException;
import com.sky.exception.ShoppingCartBusinessException;
import com.sky.mapper.AddressBookMapper;
import com.sky.mapper.OrderDetailMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.result.PageResult;
import com.sky.service.OrderService;
import com.sky.vo.OrderPaymentVO;
import com.sky.vo.OrderStatisticsVO;
import com.sky.vo.OrderSubmitVO;
import com.sky.vo.OrderVO;
import com.sky.websocket.WebSocketServer;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class OrderServiceImpl implements OrderService {

    private static final int WECHAT_PAY_METHOD = 1;

    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private OrderDetailMapper orderDetailMapper;
    @Autowired
    private AddressBookMapper addressBookMapper;
    @Autowired
    private ShoppingCartMapper shoppingCartMapper;
    @Autowired
    private DeliveryRangeValidator deliveryRangeValidator;
    @Autowired
    private Environment environment;
    @Autowired
    private WebSocketServer webSocketServer;
    /**
     * 提交订单
     * @param ordersSubmitDTO
     * @return
     */
    @Override
    @Transactional
    public OrderSubmitVO submitOrder(OrdersSubmitDTO ordersSubmitDTO) {
        Long userId = BaseContext.getCurrentId();
        // 使用当前用户地址簿中的完整地址进行配送校验，避免用到其他用户的收货信息。
        AddressBook addressBook = addressBookMapper.getById(ordersSubmitDTO.getAddressBookId());
        if (addressBook == null || userId == null || !userId.equals(addressBook.getUserId())) {
            throw new AddressBookBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
        }

        ShoppingCart shoppingCart = new ShoppingCart();
        shoppingCart.setUserId(userId);
        List<ShoppingCart> shoppingCartList = shoppingCartMapper.list(shoppingCart);
        if(shoppingCartList == null || shoppingCartList.isEmpty()){
            throw new ShoppingCartBusinessException(MessageConstant.SHOPPING_CART_IS_NULL);
        }

        String province = addressBook.getProvinceName();
        String city = addressBook.getCityName();
        // 直辖市选择器的第二栏可能是重复的市名或“市辖区”。拼接地址时直接保留省级市名和实际区名。
        if (Objects.equals(province, city) || "市辖区".equals(city)) {
            city = null;
        }
        String address = Stream.of(province, city,
                        addressBook.getDistrictName(), addressBook.getDetail())
                .filter(StringUtils::hasText)
                .collect(Collectors.joining());
        // 先校验配送距离。校验不通过时，订单和订单明细均未写入，购物车也不会被清空。
        deliveryRangeValidator.check(address);

        //向订单表插入一条数据
        Orders orders = new Orders();
        BeanUtils.copyProperties(ordersSubmitDTO, orders);
        orders.setOrderTime(LocalDateTime.now());
        orders.setPayStatus(Orders.UN_PAID);
        orders.setStatus(Orders.PENDING_PAYMENT);
        orders.setNumber(String.valueOf(System.currentTimeMillis()));
        orders.setPhone(addressBook.getPhone());
        orders.setConsignee(addressBook.getConsignee());
        orders.setAddress(address);
        orders.setUserId(userId);

        orderMapper.insert(orders);
        //向订单明细表插入n条数据

        List<OrderDetail> orderDetails = new ArrayList<>();
        for (ShoppingCart cart : shoppingCartList) {
            OrderDetail orderDetail = new OrderDetail();
            BeanUtils.copyProperties(cart, orderDetail);
            orderDetail.setOrderId(orders.getId());
            orderDetails.add(orderDetail);
        }
        orderDetailMapper.insertBatch(orderDetails);
        //清空当前用户的购物车数据
        shoppingCartMapper.clean(userId);
        //封装返回结果
        OrderSubmitVO orderSubmitVO = OrderSubmitVO.builder()
                .id(orders.getId())
                .orderNumber(orders.getNumber())
                .orderAmount(orders.getAmount())
                .orderTime(orders.getOrderTime())
                .build();
        return orderSubmitVO;
    }

    /**
     * 分页查询当前用户订单
     * @param pageNum
     * @param pageSize
     * @param status
     * @return
     */
    @Override
    @Transactional
    public PageResult pageQuery4User(Integer pageNum, Integer pageSize, Integer status) {
        PageHelper.startPage(pageNum, pageSize);
        OrdersPageQueryDTO ordersPageQueryDTO = new OrdersPageQueryDTO();
        ordersPageQueryDTO.setStatus(status);
        // 用户 ID 从登录上下文取得，使订单列表只能查询当前用户的数据。
        ordersPageQueryDTO.setUserId(BaseContext.getCurrentId());

        Page<Orders> page = orderMapper.pageQuery(ordersPageQueryDTO);

        List<OrderVO> list = new ArrayList<>();

        // 先对订单主表分页，再补齐当前页的商品明细，确保总数按订单计算。
        if(page != null && !page.isEmpty()){
            for (Orders orders : page) {
                Long orderId = orders.getId();

                List<OrderDetail> orderDetails = orderDetailMapper.getByOrderId(orderId);

                OrderVO orderVO = new OrderVO();
                BeanUtils.copyProperties(orders, orderVO);
                orderVO.setOrderDetailList(orderDetails);
                list.add(orderVO);
            }
        }
        return new PageResult(page.getTotal(), list);
    }

    @Override
    public OrderVO details(Long id) {
        return toOrderDetailVO(requireOrder(id));
    }

    @Override
    public OrderVO userDetails(Long id) {
        return toOrderDetailVO(requireUserOrder(id));
    }

    private OrderVO toOrderDetailVO(Orders orders) {
        // 商品明细使用下单时写入的快照，订单可显示当时的价格、名称和规格。
        OrderVO orderVO = new OrderVO();
        BeanUtils.copyProperties(orders, orderVO);
        orderVO.setOrderDetailList(orderDetailMapper.getByOrderId(orders.getId()));
        return orderVO;
    }

    @Override
    public void userCancelById(Long id) {
        Orders order = requireUserOrder(id);
        // 一旦商家已经接单，用户需要与商家沟通，由商家处理后续取消。
        if (!Orders.PENDING_PAYMENT.equals(order.getStatus())
                && !Orders.TO_BE_CONFIRMED.equals(order.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        cancelOrder(order, "用户取消", null);
    }

    /**
     * 再来一单
     * @param id
     */
    @Override
    public void repetition(Long id) {
        Orders order = requireUserOrder(id);
        List<OrderDetail> orderDetailList = orderDetailMapper.getByOrderId(id);
        if (orderDetailList.isEmpty()) {
            throw new OrderBusinessException("原订单没有可加入购物车的商品");
        }

        // 再来一单只恢复购物车。忽略旧明细主键，使数据库能为新增购物车记录生成主键。
        List<ShoppingCart> shoppingCartList = orderDetailList.stream().map(x -> {
            ShoppingCart shoppingCart = new ShoppingCart();
            BeanUtils.copyProperties(x, shoppingCart, "id");
            shoppingCart.setUserId(order.getUserId());
            shoppingCart.setCreateTime(LocalDateTime.now());

            return shoppingCart;
        }).collect(Collectors.toList());

        shoppingCartMapper.insertBatch(shoppingCartList);
    }

    /**
     * 订单搜索
     *
     * @param ordersPageQueryDTO
     * @return
     */
    @Override
    public PageResult conditionSearch(OrdersPageQueryDTO ordersPageQueryDTO) {
        PageHelper.startPage(ordersPageQueryDTO.getPage(), ordersPageQueryDTO.getPageSize());

        Page<Orders> page = orderMapper.pageQuery(ordersPageQueryDTO);

        // 部分订单状态，需要额外返回订单菜品信息，将Orders转化为OrderVO
        List<OrderVO> orderVOList = getOrderVOList(page);

        return new PageResult(page.getTotal(), orderVOList);
    }

    @Override
    public void reminder(Long id) {
        Orders order = requireUserOrder(id);

        webSocketServer.sendToAllClient(JSON.toJSONString(Map.of(
                "type", 2,
                "orderId", order.getId(),
                "content", "订单号：" + order.getNumber()
        )));
    }

    @Override
    public OrderStatisticsVO statistics() {
        // 工作台的三个数字使用全店订单，分别对应待接单、待派送和派送中三个业务状态。
        OrderStatisticsVO statistics = new OrderStatisticsVO();
        statistics.setToBeConfirmed(orderMapper.countStatus(Orders.TO_BE_CONFIRMED));
        statistics.setConfirmed(orderMapper.countStatus(Orders.CONFIRMED));
        statistics.setDeliveryInProgress(orderMapper.countStatus(Orders.DELIVERY_IN_PROGRESS));
        return statistics;
    }

    @Override
    public void confirm(OrdersConfirmDTO ordersConfirmDTO) {
        advanceOrder(ordersConfirmDTO.getId(), Orders.TO_BE_CONFIRMED, Orders.CONFIRMED);
    }

    @Override
    public void rejection(OrdersRejectionDTO ordersRejectionDTO) {
        Orders order = requireOrder(ordersRejectionDTO.getId());
        requireStatus(order, Orders.TO_BE_CONFIRMED);
        String reason = requireReason(ordersRejectionDTO.getRejectionReason(), "请填写拒单原因");
        // 拒单与取消共享退款规则，原因分别写入拒单原因和取消原因字段。
        cancelOrder(order, null, reason);
    }

    @Override
    public void cancel(OrdersCancelDTO ordersCancelDTO) {
        Orders order = requireOrder(ordersCancelDTO.getId());
        Integer status = order.getStatus();
        // 完成和取消均为终态。限制入口可防止重复取消、重复退款和覆盖原来的取消时间。
        if (status == null || status < Orders.PENDING_PAYMENT || status > Orders.DELIVERY_IN_PROGRESS) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        String reason = requireReason(ordersCancelDTO.getCancelReason(), "请填写取消原因");
        cancelOrder(order, reason, null);
    }

    @Override
    public void delivery(Long id) {
        advanceOrder(id, Orders.CONFIRMED, Orders.DELIVERY_IN_PROGRESS);
    }

    @Override
    public void complete(Long id) {
        advanceOrder(id, Orders.DELIVERY_IN_PROGRESS, Orders.COMPLETED);
    }

    private Orders requireOrder(Long id) {
        Orders order = id == null ? null : orderMapper.getById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        return order;
    }

    private Orders requireUserOrder(Long id) {
        Orders order = requireOrder(id);
        Long userId = BaseContext.getCurrentId();
        // 统一返回“订单不存在”，避免向当前用户透露其他用户是否拥有该订单。
        if (userId == null || !Objects.equals(userId, order.getUserId())) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        return order;
    }

    private void advanceOrder(Long id, Integer expectedStatus, Integer nextStatus) {
        requireStatus(requireOrder(id), expectedStatus);
        Orders changes = Orders.builder().id(id).status(nextStatus).build();
        // 派送开始时只切换状态。收到完成操作后，deliveryTime 才记录实际送达时间。
        if (Orders.COMPLETED.equals(nextStatus)) {
            changes.setDeliveryTime(LocalDateTime.now());
        }
        saveStatusChange(changes, expectedStatus);
    }

    private void cancelOrder(Orders order, String cancelReason, String rejectionReason) {
        Orders changes = Orders.builder()
                .id(order.getId())
                .status(Orders.CANCELLED)
                .cancelReason(cancelReason)
                .rejectionReason(rejectionReason)
                .cancelTime(LocalDateTime.now())
                .build();
        if (Orders.PAID.equals(order.getPayStatus())) {
            // mock-payment 只记录本地退款结果。真实支付停用期间，已支付订单保留原状态等待处理。
            if (!isMockPaymentEnabled()) {
                throw new OrderBusinessException("当前环境未开通微信退款");
            }
            // 业务状态表示订单已取消，支付状态独立记录已退款。两者在同一条 SQL 中更新。
            changes.setPayStatus(Orders.REFUND);
        }
        saveStatusChange(changes, order.getStatus());
    }

    private void requireStatus(Orders order, Integer expectedStatus) {
        if (!expectedStatus.equals(order.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
    }

    private String requireReason(String reason, String message) {
        if (!StringUtils.hasText(reason)) {
            throw new OrderBusinessException(message);
        }
        return reason.strip();
    }

    private void saveStatusChange(Orders changes, int expectedStatus) {
        // 校验后，订单仍可能被另一请求修改。只有更新命中一行才代表这次操作成功。
        if (orderMapper.updateIfStatus(changes, expectedStatus) == 0) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
    }

    /**
     * 本地模式下模拟微信支付成功。正式预支付代码保留在下方。
     * 正式模式用预支付参数拉起收银台，再通过核实后的微信通知确认支付结果。
     */
    @Override
    public OrderPaymentVO payment(OrdersPaymentDTO ordersPaymentDTO) throws Exception {
        // 模拟支付需要显式启用 mock-payment，并且只能在服务绑定 127.0.0.1 时执行。
        if (isMockPaymentEnabled()) {
            return simulatePayment(ordersPaymentDTO);
        }

        // 恢复前需要配置商户号、商户证书序列号、私钥、APIv3 密钥及验签凭据和通知地址。
        // 补齐 UserMapper.getById 和 WeChatPayUtil 的注入。按当前用户查询其待支付订单，
        // 将下方课程示例的 0.01 元替换为服务端核算并保存的订单应付金额。
        // 完成适配后，在联调环境启用下面的代码并移除停用提示，验证预支付和回调流程。
        /*
        // 当前登录用户id
        Long userId = BaseContext.getCurrentId();
        User user = userMapper.getById(userId);

        //调用微信支付接口，生成预支付交易单
        JSONObject jsonObject = weChatPayUtil.pay(
                ordersPaymentDTO.getOrderNumber(), //商户订单号
                new BigDecimal(0.01), //支付金额，单位 元
                "苍穹外卖订单", //商品描述
                user.getOpenid() //微信用户的openid
        );

        if (jsonObject.getString("code") != null && jsonObject.getString("code").equals("ORDERPAID")) {
            throw new OrderBusinessException("该订单已支付");
        }

        OrderPaymentVO vo = jsonObject.toJavaObject(OrderPaymentVO.class);
        vo.setPackageStr(jsonObject.getString("package"));

        return vo;
        */
        throw new OrderBusinessException("当前环境未开通微信支付");
    }

    private boolean isMockPaymentEnabled() {
        return environment.matchesProfiles("dev & mock-payment")
                && "127.0.0.1".equals(environment.getProperty("server.address"));
    }

    private OrderPaymentVO simulatePayment(OrdersPaymentDTO payment) {
        if (!Integer.valueOf(WECHAT_PAY_METHOD).equals(payment.getPayMethod())) {
            throw new OrderBusinessException("请选择微信支付");
        }
        String orderNumber = payment.getOrderNumber();
        if (!StringUtils.hasText(orderNumber)) {
            throw new OrderBusinessException("订单号不能为空");
        }

        Long userId = BaseContext.getCurrentId();
        Orders order = orderMapper.getByNumberAndUserId(orderNumber, userId);
        if (order == null) {
            throw new OrderBusinessException("订单不存在");
        }

        if (!markPaidAndNotify(order)) {
            // 并发或重试时以数据库最新状态为准，已完成支付的订单可重复读取成功结果。
            Orders current = orderMapper.getByNumberAndUserId(orderNumber, userId);
            if (current == null || !Orders.PAID.equals(current.getPayStatus())
                    || Orders.CANCELLED.equals(current.getStatus())) {
                throw new OrderBusinessException("当前订单状态不可支付");
            }
        }

        return OrderPaymentVO.builder().mock(true).build();
    }

    /**
     * 收到并核实微信支付成功通知后，记录支付状态和结账时间，并转为待接单。
     *
     * @param outTradeNo
     */
    @Override
    public void paySuccess(String outTradeNo) {
        Orders order = orderMapper.getByNumber(outTradeNo);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        markPaidAndNotify(order);
    }

    private boolean markPaidAndNotify(Orders order) {
        Orders changes = Orders.builder()
                .id(order.getId())
                .userId(order.getUserId())
                .status(Orders.TO_BE_CONFIRMED)
                .payStatus(Orders.PAID)
                .payMethod(WECHAT_PAY_METHOD)
                .checkoutTime(LocalDateTime.now())
                .build();

        if (orderMapper.markPaidIfPending(changes, Orders.PENDING_PAYMENT, Orders.UN_PAID) == 0) {
            return false;
        }
        webSocketServer.sendToAllClient(JSON.toJSONString(Map.of(
                "type", 1,
                "orderId", order.getId(),
                "content", "订单号：" + order.getNumber())));
        return true;
    }

    private List<OrderVO> getOrderVOList(Page<Orders> page) {
        // 需要返回订单菜品信息，自定义OrderVO响应结果
        List<OrderVO> orderVOList = new ArrayList<>();

        List<Orders> ordersList = page.getResult();
        if (!CollectionUtils.isEmpty(ordersList)) {
            for (Orders orders : ordersList) {
                // 将共同字段复制到OrderVO
                OrderVO orderVO = new OrderVO();
                BeanUtils.copyProperties(orders, orderVO);
                String orderDishes = getOrderDishesStr(orders);

                // 将订单菜品信息封装到orderVO中，并添加到orderVOList
                orderVO.setOrderDishes(orderDishes);
                orderVOList.add(orderVO);
            }
        }
        return orderVOList;
    }

    /**
     * 根据订单id获取菜品信息字符串
     *
     * @param orders
     * @return
     */
    private String getOrderDishesStr(Orders orders) {
        // 查询订单菜品详情信息（订单中的菜品和数量）
        List<OrderDetail> orderDetailList = orderDetailMapper.getByOrderId(orders.getId());

        // 将每一条订单菜品信息拼接为字符串（格式：宫保鸡丁*3；）
        List<String> orderDishList = orderDetailList.stream().map(x -> {
            String orderDish = x.getName() + "*" + x.getNumber() + ";";
            return orderDish;
        }).collect(Collectors.toList());

        // 将该订单对应的所有菜品信息拼接在一起
        return String.join("", orderDishList);
    }
}
