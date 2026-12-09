package com.sky.service;

import com.sky.dto.OrdersCancelDTO;
import com.sky.dto.OrdersConfirmDTO;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.dto.OrdersPaymentDTO;
import com.sky.dto.OrdersRejectionDTO;
import com.sky.dto.OrdersSubmitDTO;
import com.sky.result.PageResult;
import com.sky.vo.OrderPaymentVO;
import com.sky.vo.OrderStatisticsVO;
import com.sky.vo.OrderSubmitVO;
import com.sky.vo.OrderVO;

public interface OrderService {
    /**
     * 提交订单
     * @param ordersSubmitDTO
     * @return
     */
    OrderSubmitVO submitOrder(OrdersSubmitDTO ordersSubmitDTO);

    /**
     * 发起订单支付。小程序通过返回的 mock 字段识别本地模拟结果。
     */
    OrderPaymentVO payment(OrdersPaymentDTO ordersPaymentDTO) throws Exception;

    /**
     * 收到并核实微信支付成功通知后更新订单状态。
     * @param outTradeNo
     */
    void paySuccess(String outTradeNo);

    /**
     * 分页查询用户订单
     * @param page
     * @param pageSize
     * @param status
     * @return
     */
    PageResult pageQuery4User(Integer page, Integer pageSize, Integer status);

    /**
     * 商家查询指定订单的基本信息和商品明细。
     */
    OrderVO details(Long id);

    /**
     * 用户查询自己的订单详情。订单归属由当前登录用户决定。
     */
    OrderVO userDetails(Long id);

    /**
     * 用户取消订单
     * @param id
     */
    void userCancelById(Long id);

    /**
     * 用户重复下单
     * @param id
     */
    void repetition(Long id);

    /**
     * 条件查询订单
     * @param ordersPageQueryDTO
     * @return
     */
    PageResult conditionSearch(OrdersPageQueryDTO ordersPageQueryDTO);

    /** 统计商家工作台的待接单、待派送和派送中订单。 */
    OrderStatisticsVO statistics();

    /** 接受待接单的订单，使其进入待派送状态。 */
    void confirm(OrdersConfirmDTO ordersConfirmDTO);

    /** 拒绝待接单的订单，并保存拒单原因。 */
    void rejection(OrdersRejectionDTO ordersRejectionDTO);

    /** 商家取消尚未结束的订单，并保存取消原因。 */
    void cancel(OrdersCancelDTO ordersCancelDTO);

    /** 将已接单的订单改为派送中。 */
    void delivery(Long id);

    /** 完成派送中的订单，并记录实际送达时间。 */
    void complete(Long id);

    /** 用户催单 */
    void reminder(Long id);
}
