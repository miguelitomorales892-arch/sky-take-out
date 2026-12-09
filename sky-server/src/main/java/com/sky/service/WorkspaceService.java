package com.sky.service;

import com.sky.vo.BusinessDataVO;
import com.sky.vo.DishOverViewVO;
import com.sky.vo.OrderOverViewVO;
import com.sky.vo.SetmealOverViewVO;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

public interface WorkspaceService {

    /**
     * 根据左闭右开的时间段统计营业数据。
     */
    BusinessDataVO getBusinessData(LocalDateTime begin, LocalDateTime endExclusive);

    /** 查询同一日期区间的营业数据概览和每日明细，结束日期不计入区间。 */
    BusinessDataReport getBusinessDataReport(LocalDate begin, LocalDate endExclusive);

    /**
     * 查询订单管理数据
     * @return
     */
    OrderOverViewVO getOrderOverView();

    /**
     * 查询菜品总览
     * @return
     */
    DishOverViewVO getDishOverView();

    /**
     * 查询套餐总览
     * @return
     */
    SetmealOverViewVO getSetmealOverView();

    record BusinessDataReport(BusinessDataVO summary, Map<LocalDate, BusinessDataVO> daily) {
    }
}
