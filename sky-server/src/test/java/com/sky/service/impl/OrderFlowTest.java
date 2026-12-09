package com.sky.service.impl;

import com.alibaba.fastjson.JSON;
import com.sky.context.BaseContext;
import com.sky.entity.AddressBook;
import com.sky.entity.Orders;
import com.sky.entity.ShoppingCart;
import com.sky.exception.OrderBusinessException;
import com.sky.handler.GlobalExceptionHandler;
import com.sky.mapper.AddressBookMapper;
import com.sky.mapper.OrderDetailMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.task.OrderTask;
import com.sky.websocket.WebSocketServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderFlowTest {

    private final OrderMapper orderMapper = mock(OrderMapper.class);
    private final OrderDetailMapper orderDetailMapper = mock(OrderDetailMapper.class);
    private final AddressBookMapper addressBookMapper = mock(AddressBookMapper.class);
    private final ShoppingCartMapper shoppingCartMapper = mock(ShoppingCartMapper.class);
    private final DeliveryRangeValidator deliveryRangeValidator = mock(DeliveryRangeValidator.class);
    private final WebSocketServer webSocketServer = mock(WebSocketServer.class);
    private OrderServiceImpl service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        MockEnvironment environment = new MockEnvironment().withProperty("server.address", "127.0.0.1");
        environment.setActiveProfiles("dev", "mock-payment");
        service = new OrderServiceImpl();
        ReflectionTestUtils.setField(service, "orderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "orderDetailMapper", orderDetailMapper);
        ReflectionTestUtils.setField(service, "addressBookMapper", addressBookMapper);
        ReflectionTestUtils.setField(service, "shoppingCartMapper", shoppingCartMapper);
        ReflectionTestUtils.setField(service, "deliveryRangeValidator", deliveryRangeValidator);
        ReflectionTestUtils.setField(service, "environment", environment);
        ReflectionTestUtils.setField(service, "webSocketServer", webSocketServer);
        var adminController = new com.sky.controller.admin.OrderController();
        var userController = new com.sky.controller.user.OrderController();
        ReflectionTestUtils.setField(adminController, "orderService", service);
        ReflectionTestUtils.setField(userController, "orderService", service);
        mvc = MockMvcBuilders.standaloneSetup(adminController, userController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void clearCurrentUser() {
        BaseContext.removeCurrentId();
    }

    @Test
    void cancelsOnlyOrdersPendingForMoreThanFifteenMinutes() {
        OrderTask task = new OrderTask();
        ReflectionTestUtils.setField(task, "orderMapper", orderMapper);
        Orders pending = Orders.builder().id(42L).payStatus(Orders.UN_PAID).payMethod(1).build();
        when(orderMapper.getByStatusAndOrderTimeLT(eq(Orders.PENDING_PAYMENT), any()))
                .thenReturn(List.of(pending));

        task.processTimeoutOrder();

        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(orderMapper).getByStatusAndOrderTimeLT(eq(Orders.PENDING_PAYMENT), cutoff.capture());
        ArgumentCaptor<Orders> changes = ArgumentCaptor.forClass(Orders.class);
        verify(orderMapper).updateIfStatus(changes.capture(), eq(Orders.PENDING_PAYMENT));
        assertThat(changes.getValue()).isEqualTo(Orders.builder()
                .id(42L)
                .status(Orders.CANCELLED)
                .cancelReason("订单超时未支付，系统自动取消")
                .cancelTime(cutoff.getValue().plusMinutes(15))
                .build());
    }

    @Test
    void exposesMerchantStatistics() throws Exception {
        when(orderMapper.countStatus(2)).thenReturn(7);
        when(orderMapper.countStatus(3)).thenReturn(3);

        mvc.perform(get("/admin/order/statistics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data.toBeConfirmed").value(7))
                .andExpect(jsonPath("$.data.confirmed").value(3))
                .andExpect(jsonPath("$.data.deliveryInProgress").value(0));
    }

    @Test
    void mockPaymentNotifiesTheMerchantOnlyOnceEvenWhenRetried() throws Exception {
        BaseContext.setCurrentId(21L);
        Orders pending = Orders.builder().id(10L).number("TEST-10").userId(21L).build();
        Orders paid = Orders.builder().id(10L).number("TEST-10").userId(21L)
                .status(Orders.TO_BE_CONFIRMED).payStatus(Orders.PAID).build();
        when(orderMapper.getByNumberAndUserId("TEST-10", 21L)).thenReturn(pending, paid);
        when(orderMapper.markPaidIfPending(any(), eq(Orders.PENDING_PAYMENT), eq(Orders.UN_PAID)))
                .thenReturn(1, 0);

        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put("/user/order/payment").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"orderNumber\":\"TEST-10\",\"payMethod\":1}"))
                    .andExpect(jsonPath("$.code").value(1))
                    .andExpect(jsonPath("$.data.mock").value(true));
        }

        assertNewOrderNotification();
    }

    @Test
    void repeatedPaymentSuccessCallbackDoesNotSendAnotherNotification() {
        when(orderMapper.getByNumber("TEST-10"))
                .thenReturn(Orders.builder().id(10L).number("TEST-10").userId(21L).build());
        when(orderMapper.markPaidIfPending(any(), eq(Orders.PENDING_PAYMENT), eq(Orders.UN_PAID)))
                .thenReturn(1, 0);

        service.paySuccess("TEST-10");
        service.paySuccess("TEST-10");

        assertNewOrderNotification();
    }

    private void assertNewOrderNotification() {
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(webSocketServer).sendToAllClient(message.capture());
        assertThat(JSON.parseObject(message.getValue())).containsExactlyInAnyOrderEntriesOf(
                Map.of("type", 1, "orderId", 10, "content", "订单号：TEST-10"));
    }

    @Test
    void userCannotReadAnOrderOwnedByAnotherUser() throws Exception {
        BaseContext.setCurrentId(21L);
        when(orderMapper.getById(10L)).thenReturn(Orders.builder().id(10L).userId(34L).build());

        mvc.perform(get("/user/order/orderDetail/10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("订单不存在"));
        verifyNoInteractions(orderDetailMapper);
    }

    @Test
    void cannotFinishAnOrderBeforeItIsOutForDelivery() throws Exception {
        when(orderMapper.getById(10L)).thenReturn(Orders.builder().id(10L).status(3).build());

        mvc.perform(put("/admin/order/complete/10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("订单状态错误"));
        verify(orderMapper, never()).updateIfStatus(any(), anyInt());
    }

    @Test
    void merchantCanConfirmDispatchAndCompleteInThatOrder() throws Exception {
        when(orderMapper.getById(10L)).thenReturn(
                Orders.builder().id(10L).status(2).build(),
                Orders.builder().id(10L).status(3).build(),
                Orders.builder().id(10L).status(4).build());
        when(orderMapper.updateIfStatus(any(), anyInt())).thenReturn(1);

        mvc.perform(put("/admin/order/confirm")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"id\":10}"))
                .andExpect(jsonPath("$.code").value(1));
        mvc.perform(put("/admin/order/delivery/10")).andExpect(jsonPath("$.code").value(1));
        mvc.perform(put("/admin/order/complete/10")).andExpect(jsonPath("$.code").value(1));

        ArgumentCaptor<Orders> changes = ArgumentCaptor.forClass(Orders.class);
        verify(orderMapper).updateIfStatus(changes.capture(), eq(2));
        verify(orderMapper).updateIfStatus(changes.capture(), eq(3));
        verify(orderMapper).updateIfStatus(changes.capture(), eq(4));
        assertThat(changes.getAllValues()).extracting(Orders::getStatus).containsExactly(3, 4, 5);
        assertThat(changes.getAllValues().get(1).getDeliveryTime()).isNull();
        assertThat(changes.getValue().getDeliveryTime()).isNotNull();
    }

    @Test
    void staleMerchantTransitionReturnsAnError() throws Exception {
        when(orderMapper.getById(10L)).thenReturn(Orders.builder().id(10L).status(3).build());
        when(orderMapper.updateIfStatus(any(), eq(3))).thenReturn(0);

        mvc.perform(put("/admin/order/delivery/10"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("订单状态错误"));
    }

    @Test
    void rejectingAMockPaidOrderRecordsCancellationAndRefund() throws Exception {
        when(orderMapper.getById(10L)).thenReturn(Orders.builder().id(10L).status(2).payStatus(1).build());
        when(orderMapper.updateIfStatus(any(), eq(2))).thenReturn(1);

        mvc.perform(put("/admin/order/rejection").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":10,\"rejectionReason\":\"菜品已售罄\"}"))
                .andExpect(jsonPath("$.code").value(1));

        ArgumentCaptor<Orders> changes = ArgumentCaptor.forClass(Orders.class);
        verify(orderMapper).updateIfStatus(changes.capture(), eq(2));
        assertThat(changes.getValue().getStatus()).isEqualTo(6);
        assertThat(changes.getValue().getPayStatus()).isEqualTo(2);
        assertThat(changes.getValue().getRejectionReason()).isEqualTo("菜品已售罄");
        assertThat(changes.getValue().getCancelTime()).isNotNull();
    }

    @Test
    void userCanCancelAnUnpaidOrderWithoutRecordingARefund() throws Exception {
        BaseContext.setCurrentId(21L);
        when(orderMapper.getById(10L)).thenReturn(
                Orders.builder().id(10L).userId(21L).status(1).payStatus(0).build());
        when(orderMapper.updateIfStatus(any(), eq(1))).thenReturn(1);

        mvc.perform(put("/user/order/cancel/10"))
                .andExpect(jsonPath("$.code").value(1));

        ArgumentCaptor<Orders> changes = ArgumentCaptor.forClass(Orders.class);
        verify(orderMapper).updateIfStatus(changes.capture(), eq(1));
        assertThat(changes.getValue().getStatus()).isEqualTo(6);
        assertThat(changes.getValue().getPayStatus()).isNull();
        assertThat(changes.getValue().getCancelReason()).isEqualTo("用户取消");
    }

    @ParameterizedTest
    @ValueSource(strings = {"北京市", "市辖区"})
    void outOfRangeSubmissionLeavesTheCartAndOrderTablesUntouched(String cityName) throws Exception {
        BaseContext.setCurrentId(21L);
        when(addressBookMapper.getById(9L)).thenReturn(
                AddressBook.builder().userId(21L).provinceName("北京市").cityName(cityName)
                        .districtName("海淀区").detail("上地十街1号辉煌国际广场").build());
        when(shoppingCartMapper.list(any())).thenReturn(List.of(ShoppingCart.builder().number(1).build()));
        doAnswer(invocation -> {
            assertThat(invocation.<String>getArgument(0)).isEqualTo("北京市海淀区上地十街1号辉煌国际广场");
            throw new OrderBusinessException("超出配送范围");
        }).when(deliveryRangeValidator).check(anyString());

        mvc.perform(post("/user/order/submit").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressBookId\":9}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("超出配送范围"));
        verifyNoInteractions(orderMapper, orderDetailMapper);
        verify(shoppingCartMapper, never()).clean(any());
    }
}
