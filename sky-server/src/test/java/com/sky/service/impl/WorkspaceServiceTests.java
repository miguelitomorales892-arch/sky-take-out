package com.sky.service.impl;

import com.sky.entity.Orders;
import com.sky.mapper.DishMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.mapper.UserMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkspaceServiceTests {
    private final OrderMapper orderMapper = mock(OrderMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final WorkspaceServiceImpl service = new WorkspaceServiceImpl(
            orderMapper, userMapper, mock(DishMapper.class), mock(SetmealMapper.class));

    @Test
    void businessDataUsesCompletedOrdersForTurnoverAndAllOrdersForCompletionRate() {
        LocalDate date = LocalDate.of(2026, 12, 8);
        var begin = date.atStartOfDay();
        var endExclusive = date.plusDays(1).atStartOfDay();
        when(orderMapper.getDailyOrderCounts(begin, endExclusive, Orders.COMPLETED))
                .thenReturn(Map.of(date, new OrderMapper.DailyOrderCount(date, 4, 2)));
        when(orderMapper.getDailyTurnover(begin, endExclusive, Orders.COMPLETED))
                .thenReturn(Map.of(date, new OrderMapper.DailyTurnover(date, new BigDecimal("80.50"))));
        when(userMapper.getDailyNewUserCounts(begin, endExclusive))
                .thenReturn(Map.of(date, new UserMapper.DailyUserCount(date, 3)));

        var data = service.getBusinessData(begin, endExclusive);

        assertThat(data.getTurnover()).isEqualTo(80.50);
        assertThat(data.getValidOrderCount()).isEqualTo(2);
        assertThat(data.getOrderCompletionRate()).isEqualTo(0.5);
        assertThat(data.getUnitPrice()).isEqualTo(40.25);
        assertThat(data.getNewUsers()).isEqualTo(3);
    }

    @Test
    void businessDataReturnsZerosForAnEmptyPeriod() {
        LocalDate date = LocalDate.of(2026, 12, 8);

        var data = service.getBusinessData(date.atStartOfDay(), date.plusDays(1).atStartOfDay());

        assertThat(data.getTurnover()).isZero();
        assertThat(data.getValidOrderCount()).isZero();
        assertThat(data.getOrderCompletionRate()).isZero();
        assertThat(data.getUnitPrice()).isZero();
        assertThat(data.getNewUsers()).isZero();
    }
}
