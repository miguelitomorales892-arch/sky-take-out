package com.sky.task;


import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务类 定时处理订单状态
 */
@Slf4j
@Component
public class OrderTask {
    @Autowired
    private OrderMapper orderMapper;

    /**
     * 处理超时订单
     */
    @Scheduled(cron = "0 * * * * ?") // 每分钟触发
    public void processTimeoutOrder(){
        LocalDateTime now = LocalDateTime.now();
        log.info("处理超时订单: {}", now);
        List<Orders> ordersList = orderMapper.getByStatusAndOrderTimeLT(Orders.PENDING_PAYMENT, now.minusMinutes(15));

        if(ordersList != null && !ordersList.isEmpty()){
            for (Orders orders : ordersList) {
                Orders changes = Orders.builder()
                        .id(orders.getId())
                        .status(Orders.CANCELLED)
                        .cancelReason("订单超时未支付，系统自动取消")
                        .cancelTime(now)
                        .build();
                orderMapper.updateIfStatus(changes, Orders.PENDING_PAYMENT);
            }
        }
    }

    /**
     * 处理派送中的订单
     */
    @Scheduled(cron = "0 0 1 * * ?") // 每天凌晨1点触发
    public void processDeliveryOrder(){
        log.info("定时处理处于派送中的订单: {}", LocalDateTime.now());

        List<Orders> ordersList = orderMapper.getByStatusAndOrderTimeLT(Orders.DELIVERY_IN_PROGRESS, LocalDateTime.now().plusMinutes(-60));

        if(ordersList != null && !ordersList.isEmpty()){
            for (Orders orders : ordersList) {
                Orders changes = Orders.builder().id(orders.getId()).status(Orders.COMPLETED).build();
                orderMapper.updateIfStatus(changes, Orders.DELIVERY_IN_PROGRESS);
            }
        }
    }
}
