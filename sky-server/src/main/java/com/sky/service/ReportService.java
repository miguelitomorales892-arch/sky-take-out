package com.sky.service;

import com.sky.vo.OrderReportVO;
import com.sky.vo.SalesTop10ReportVO;
import com.sky.vo.TurnoverReportVO;
import com.sky.vo.UserReportVO;

import java.time.LocalDate;

/** 管理端数据报表。统计区间包含开始日期和结束日期。 */
public interface ReportService {
    /** 按下单日期汇总已完成订单的金额。 */
    TurnoverReportVO getTurnover(LocalDate begin, LocalDate end);

    /** 统计每日新增用户数和截至当天的累计用户数。 */
    UserReportVO getUserStatistics(LocalDate begin, LocalDate end);

    /** 统计每日订单数、已完成订单数和整个区间的完成率。 */
    OrderReportVO getOrderStatistics(LocalDate begin, LocalDate end);

    /** 按销售份数统计已完成订单中的销量前十商品。 */
    SalesTop10ReportVO getSalesTop10(LocalDate begin, LocalDate end);

    /** 生成截至昨天的 30 天运营数据报表。 */
    byte[] exportBusinessData();
}
