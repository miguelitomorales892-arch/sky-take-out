package com.sky.service.impl;

import com.sky.constant.StatusConstant;
import com.sky.entity.Orders;
import com.sky.mapper.DishMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.mapper.UserMapper;
import com.sky.service.WorkspaceService;
import com.sky.vo.BusinessDataVO;
import com.sky.vo.DishOverViewVO;
import com.sky.vo.OrderOverViewVO;
import com.sky.vo.SetmealOverViewVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WorkspaceServiceImpl implements WorkspaceService {
    private final OrderMapper orderMapper;
    private final UserMapper userMapper;
    private final DishMapper dishMapper;
    private final SetmealMapper setmealMapper;

    // 同一份快照内汇总营业额和订单数，避免订单状态变化导致平均客单价失真。
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BusinessDataVO getBusinessData(LocalDateTime begin, LocalDateTime endExclusive) {
        return queryBusinessData(begin, endExclusive).summarize();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BusinessDataReport getBusinessDataReport(LocalDate begin, LocalDate endExclusive) {
        // 整段数据按天聚合一次，概览和明细使用同一份查询结果。
        DailyBusinessData data = queryBusinessData(begin.atStartOfDay(), endExclusive.atStartOfDay());
        Map<LocalDate, BusinessDataVO> daily = new HashMap<>();
        begin.datesUntil(endExclusive).forEach(date -> daily.put(date, data.forDate(date)));
        return new BusinessDataReport(data.summarize(), daily);
    }

    private DailyBusinessData queryBusinessData(LocalDateTime begin, LocalDateTime endExclusive) {
        return new DailyBusinessData(
                orderMapper.getDailyOrderCounts(begin, endExclusive, Orders.COMPLETED),
                orderMapper.getDailyTurnover(begin, endExclusive, Orders.COMPLETED),
                userMapper.getDailyNewUserCounts(begin, endExclusive));
    }

    @Override
    public OrderOverViewVO getOrderOverView() {
        LocalDate today = LocalDate.now();
        return orderMapper.getOrderOverview(
                today.atStartOfDay(), today.plusDays(1).atStartOfDay(),
                Orders.TO_BE_CONFIRMED, Orders.CONFIRMED, Orders.COMPLETED, Orders.CANCELLED);
    }

    @Override
    public DishOverViewVO getDishOverView() {
        return dishMapper.getOverview(StatusConstant.ENABLE, StatusConstant.DISABLE);
    }

    @Override
    public SetmealOverViewVO getSetmealOverView() {
        return setmealMapper.getOverview(StatusConstant.ENABLE, StatusConstant.DISABLE);
    }

    private record DailyBusinessData(
            Map<LocalDate, OrderMapper.DailyOrderCount> orderCounts,
            Map<LocalDate, OrderMapper.DailyTurnover> turnovers,
            Map<LocalDate, UserMapper.DailyUserCount> userCounts) {

        private BusinessDataVO summarize() {
            int totalOrders = orderCounts.values().stream().mapToInt(OrderMapper.DailyOrderCount::totalCount).sum();
            int validOrders = orderCounts.values().stream().mapToInt(OrderMapper.DailyOrderCount::validCount).sum();
            BigDecimal turnover = turnovers.values().stream()
                    .map(OrderMapper.DailyTurnover::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            int newUsers = userCounts.values().stream().mapToInt(UserMapper.DailyUserCount::userCount).sum();
            return toBusinessData(totalOrders, validOrders, turnover, newUsers);
        }

        private BusinessDataVO forDate(LocalDate date) {
            var orders = orderCounts.get(date);
            var turnover = turnovers.get(date);
            var users = userCounts.get(date);
            return toBusinessData(
                    orders == null ? 0 : orders.totalCount(),
                    orders == null ? 0 : orders.validCount(),
                    turnover == null ? BigDecimal.ZERO : turnover.amount(),
                    users == null ? 0 : users.userCount());
        }

        private static BusinessDataVO toBusinessData(int totalOrders, int validOrders, BigDecimal turnover, int newUsers) {
            double amount = turnover.doubleValue();
            return BusinessDataVO.builder()
                    .turnover(amount)
                    .validOrderCount(validOrders)
                    .orderCompletionRate(totalOrders == 0 ? 0.0 : (double) validOrders / totalOrders)
                    .unitPrice(validOrders == 0 ? 0.0 : amount / validOrders)
                    .newUsers(newUsers)
                    .build();
        }
    }
}
