package com.sky.mapper;


import com.github.pagehelper.Page;
import com.sky.dto.GoodsSalesDTO;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.entity.Orders;
import com.sky.vo.OrderOverViewVO;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface OrderMapper {
    /**
     * 插入订单数据
     * @param orders
     */
    void insert(Orders orders);

    /**
     * 根据订单号查询订单
     * @param orderNumber
     */
    @Select("select * from orders where number = #{orderNumber}")
    Orders getByNumber(String orderNumber);

    @Select("select * from orders where number = #{orderNumber} and user_id = #{userId}")
    Orders getByNumberAndUserId(@Param("orderNumber") String orderNumber, @Param("userId") Long userId);

    /**
     * 仅转换当前用户仍待付款的订单，避免重复提交覆盖第一次结账时间。
     */
    int markPaidIfPending(@Param("order") Orders order,
                          @Param("pendingStatus") int pendingStatus,
                          @Param("unpaidStatus") int unpaidStatus);

    /**
     * 仅在数据库中的订单状态仍与读取时一致时写入变更。
     * 返回 0 表示没有符合条件的订单。
     */
    int updateIfStatus(@Param("order") Orders order, @Param("expectedStatus") int expectedStatus);

    /** 统计指定状态的订单数，匹配不到订单时返回 0。 */
    @Select("select count(*) from orders where status = #{status}")
    int countStatus(int status);

    /**
     * 订单分页查询
     * @param ordersPageQueryDTO
     */
    Page<Orders> pageQuery(OrdersPageQueryDTO ordersPageQueryDTO);

    /**
     * 根据id查询订单
     * @param id
     */
    @Select("select * from orders where id = #{id}")
    Orders getById(Long id);

    /**
     * 根据状态和订单时间查询订单
     * @param status
     * @param orderTime
     */
    @Select("select * from orders where status = #{status} and order_time < #{orderTime}")
    List<Orders> getByStatusAndOrderTimeLT(Integer status, LocalDateTime orderTime);

    @MapKey("date")
    Map<LocalDate, DailyTurnover> getDailyTurnover(@Param("begin") LocalDateTime begin,
                                                  @Param("endExclusive") LocalDateTime endExclusive,
                                                  @Param("completedStatus") int completedStatus);

    @MapKey("date")
    Map<LocalDate, DailyOrderCount> getDailyOrderCounts(@Param("begin") LocalDateTime begin,
                                                       @Param("endExclusive") LocalDateTime endExclusive,
                                                       @Param("completedStatus") int completedStatus);

    List<GoodsSalesDTO> getSalesTop10(@Param("begin") LocalDateTime begin,
                                     @Param("endExclusive") LocalDateTime endExclusive,
                                     @Param("completedStatus") int completedStatus);

    OrderOverViewVO getOrderOverview(@Param("begin") LocalDateTime begin,
                                    @Param("endExclusive") LocalDateTime endExclusive,
                                    @Param("waiting") int waiting,
                                    @Param("confirmed") int confirmed,
                                    @Param("completed") int completed,
                                    @Param("cancelled") int cancelled);

    record DailyTurnover(LocalDate date, BigDecimal amount) {
    }

    record DailyOrderCount(LocalDate date, int totalCount, int validCount) {
    }
}
