package com.sky.service.impl;

import com.sky.dto.GoodsSalesDTO;
import com.sky.entity.Orders;
import com.sky.exception.BaseException;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.UserMapper;
import com.sky.service.ReportService;
import com.sky.service.WorkspaceService;
import com.sky.vo.BusinessDataVO;
import com.sky.vo.OrderReportVO;
import com.sky.vo.SalesTop10ReportVO;
import com.sky.vo.TurnoverReportVO;
import com.sky.vo.UserReportVO;
import lombok.RequiredArgsConstructor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReportServiceImpl implements ReportService {
    private static final int EXPORT_DAYS = 30;
    private static final int DETAIL_START_ROW = 7; // Excel 第 8 行，POI 从 0 开始编号。
    private static final String REPORT_TEMPLATE = "template/运营数据报表模板.xlsx";

    private final OrderMapper orderMapper;
    private final UserMapper userMapper;
    private final WorkspaceService workspaceService;

    @Override
    public TurnoverReportVO getTurnover(LocalDate begin, LocalDate end) {
        LocalDateTime endExclusive = endExclusive(begin, end);
        Map<LocalDate, OrderMapper.DailyTurnover> turnoverByDate =
                orderMapper.getDailyTurnover(begin.atStartOfDay(), endExclusive, Orders.COMPLETED);
        // SQL 分组只返回有记录的日期。按完整日期序列补零，让营业额与图表横轴逐项对齐。
        List<LocalDate> dates = begin.datesUntil(endExclusive.toLocalDate()).toList();
        StringJoiner turnoverList = new StringJoiner(",");
        for (LocalDate date : dates) {
            OrderMapper.DailyTurnover daily = turnoverByDate.get(date);
            turnoverList.add(daily == null ? "0" : daily.amount().toPlainString());
        }

        return TurnoverReportVO.builder()
                .dateList(StringUtils.collectionToCommaDelimitedString(dates))
                .turnoverList(turnoverList.toString())
                .build();
    }

    @Override
    // 两次查询使用同一个数据库快照，避免并发注册造成累计基数与新增数据不一致。
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public UserReportVO getUserStatistics(LocalDate begin, LocalDate end) {
        LocalDateTime endExclusive = endExclusive(begin, end);
        LocalDateTime beginTime = begin.atStartOfDay();
        // 先取区间开始前的用户数，再逐天加上新增用户数，得到每天结束时的累计值。
        int totalUsers = userMapper.countCreatedBefore(beginTime);
        Map<LocalDate, UserMapper.DailyUserCount> newUsersByDate =
                userMapper.getDailyNewUserCounts(beginTime, endExclusive);
        List<LocalDate> dates = begin.datesUntil(endExclusive.toLocalDate()).toList();
        StringJoiner newUserList = new StringJoiner(",");
        StringJoiner totalUserList = new StringJoiner(",");
        for (LocalDate date : dates) {
            UserMapper.DailyUserCount daily = newUsersByDate.get(date);
            int newUsers = daily == null ? 0 : daily.userCount();
            totalUsers += newUsers;
            newUserList.add(Integer.toString(newUsers));
            totalUserList.add(Integer.toString(totalUsers));
        }

        return UserReportVO.builder()
                .dateList(StringUtils.collectionToCommaDelimitedString(dates))
                .newUserList(newUserList.toString())
                .totalUserList(totalUserList.toString())
                .build();
    }

    @Override
    public OrderReportVO getOrderStatistics(LocalDate begin, LocalDate end) {
        LocalDateTime endExclusive = endExclusive(begin, end);
        Map<LocalDate, OrderMapper.DailyOrderCount> ordersByDate =
                orderMapper.getDailyOrderCounts(begin.atStartOfDay(), endExclusive, Orders.COMPLETED);
        List<LocalDate> dates = begin.datesUntil(endExclusive.toLocalDate()).toList();
        StringJoiner orderCountList = new StringJoiner(",");
        StringJoiner validOrderCountList = new StringJoiner(",");
        int totalOrderCount = 0;
        int validOrderCount = 0;
        for (LocalDate date : dates) {
            OrderMapper.DailyOrderCount daily = ordersByDate.get(date);
            int orders = daily == null ? 0 : daily.totalCount();
            int validOrders = daily == null ? 0 : daily.validCount();
            totalOrderCount += orders;
            validOrderCount += validOrders;
            orderCountList.add(Integer.toString(orders));
            validOrderCountList.add(Integer.toString(validOrders));
        }

        return OrderReportVO.builder()
                .dateList(StringUtils.collectionToCommaDelimitedString(dates))
                .orderCountList(orderCountList.toString())
                .validOrderCountList(validOrderCountList.toString())
                .totalOrderCount(totalOrderCount)
                .validOrderCount(validOrderCount)
                // 按整个区间的订单数计算比例，交由前端显示百分比。没有订单时返回 0。
                .orderCompletionRate(totalOrderCount == 0 ? 0.0 : (double) validOrderCount / totalOrderCount)
                .build();
    }

    @Override
    public SalesTop10ReportVO getSalesTop10(LocalDate begin, LocalDate end) {
        LocalDateTime endExclusive = endExclusive(begin, end);
        List<GoodsSalesDTO> sales =
                orderMapper.getSalesTop10(begin.atStartOfDay(), endExclusive, Orders.COMPLETED);

        return SalesTop10ReportVO.builder()
                .nameList(sales.stream().map(GoodsSalesDTO::getName).collect(Collectors.joining(",")))
                .numberList(sales.stream().map(item -> item.getNumber().toString()).collect(Collectors.joining(",")))
                .build();
    }

    private LocalDateTime endExclusive(LocalDate begin, LocalDate end) {
        if (begin == null || end == null) {
            throw new BaseException("请选择统计的开始日期和结束日期");
        }
        if (begin.isAfter(end)) {
            throw new BaseException("开始日期不能晚于结束日期");
        }
        if (end.equals(LocalDate.MAX)) {
            throw new BaseException("结束日期超出可统计范围");
        }
        // 用次日零点作排他上界，纳入结束日的整天数据，也能覆盖带小数秒的记录。
        return end.plusDays(1).atStartOfDay();
    }

    @Override
    public byte[] exportBusinessData() {
        LocalDate today = LocalDate.now();
        LocalDate begin = today.minusDays(EXPORT_DAYS);
        WorkspaceService.BusinessDataReport report = workspaceService.getBusinessDataReport(begin, today);
        BusinessDataVO summary = report.summary();

        try (var template = new ClassPathResource(REPORT_TEMPLATE).getInputStream();
             var workbook = new XSSFWorkbook(template);
             var output = new ByteArrayOutputStream()) {
            var sheet = workbook.getSheet("Sheet1");
            sheet.getRow(1).getCell(1).setCellValue(begin + "至" + today.minusDays(1));
            sheet.getRow(3).getCell(2).setCellValue(summary.getTurnover());
            sheet.getRow(3).getCell(4).setCellValue(summary.getOrderCompletionRate());
            sheet.getRow(3).getCell(6).setCellValue(summary.getNewUsers());
            sheet.getRow(4).getCell(2).setCellValue(summary.getValidOrderCount());
            sheet.getRow(4).getCell(4).setCellValue(summary.getUnitPrice());

            for (int i = 0; i < EXPORT_DAYS; i++) {
                LocalDate date = begin.plusDays(i);
                BusinessDataVO daily = report.daily().get(date);
                var row = sheet.getRow(DETAIL_START_ROW + i);
                row.getCell(1).setCellValue(date.toString());
                row.getCell(2).setCellValue(daily.getTurnover());
                row.getCell(3).setCellValue(daily.getValidOrderCount());
                row.getCell(4).setCellValue(daily.getOrderCompletionRate());
                row.getCell(5).setCellValue(daily.getUnitPrice());
                row.getCell(6).setCellValue(daily.getNewUsers());
            }

            workbook.write(output);
            return output.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("生成运营数据报表失败", e);
        }
    }
}
