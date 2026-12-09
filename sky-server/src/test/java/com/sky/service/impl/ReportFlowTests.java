package com.sky.service.impl;

import com.sky.controller.admin.ReportController;
import com.sky.entity.Orders;
import com.sky.handler.GlobalExceptionHandler;
import com.sky.mapper.DishMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.mapper.UserMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReportFlowTests {
    private final OrderMapper orderMapper = mock(OrderMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final WorkspaceServiceImpl workspaceService =
            new WorkspaceServiceImpl(orderMapper, userMapper, mock(DishMapper.class), mock(SetmealMapper.class));
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new ReportController(new ReportServiceImpl(orderMapper, userMapper, workspaceService)))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void orderReportFillsMissingDaysAndUsesTotalsForCompletionRate() throws Exception {
        LocalDate begin = LocalDate.of(2026, 12, 1);
        LocalDate end = begin.plusDays(2);
        when(orderMapper.getDailyOrderCounts(begin.atStartOfDay(), end.plusDays(1).atStartOfDay(), Orders.COMPLETED))
                .thenReturn(Map.of(begin, new OrderMapper.DailyOrderCount(begin, 1, 1),
                        end, new OrderMapper.DailyOrderCount(end, 3, 1)));

        mvc.perform(get("/admin/report/ordersStatistics")
                        .param("begin", begin.toString())
                        .param("end", end.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data.dateList").value("2026-12-01,2026-12-02,2026-12-03"))
                .andExpect(jsonPath("$.data.orderCountList").value("1,0,3"))
                .andExpect(jsonPath("$.data.validOrderCountList").value("1,0,1"))
                .andExpect(jsonPath("$.data.totalOrderCount").value(4))
                .andExpect(jsonPath("$.data.validOrderCount").value(2))
                .andExpect(jsonPath("$.data.orderCompletionRate").value(0.5));
    }

    @Test
    void rejectsReversedDateRangeBeforeQuerying() throws Exception {
        mvc.perform(get("/admin/report/top10").param("begin", "2026-12-03").param("end", "2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("开始日期不能晚于结束日期"));

        verifyNoInteractions(orderMapper, userMapper);
    }

    @Test
    void exportsThirtyCompletedDaysWithSummaryAndDailyNumbers() throws Exception {
        LocalDate today = LocalDate.now();
        LocalDate begin = today.minusDays(30);
        LocalDate yesterday = today.minusDays(1);
        var beginTime = begin.atStartOfDay();
        var endExclusive = today.atStartOfDay();
        when(orderMapper.getDailyOrderCounts(beginTime, endExclusive, Orders.COMPLETED))
                .thenReturn(Map.of(begin, new OrderMapper.DailyOrderCount(begin, 1, 1),
                        yesterday, new OrderMapper.DailyOrderCount(yesterday, 3, 1)));
        when(orderMapper.getDailyTurnover(beginTime, endExclusive, Orders.COMPLETED))
                .thenReturn(Map.of(begin, new OrderMapper.DailyTurnover(begin, new BigDecimal("20.50")),
                        yesterday, new OrderMapper.DailyTurnover(yesterday, new BigDecimal("40.00"))));
        when(userMapper.getDailyNewUserCounts(beginTime, endExclusive))
                .thenReturn(Map.of(yesterday, new UserMapper.DailyUserCount(yesterday, 2)));

        var response = mvc.perform(get("/admin/report/export"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andReturn().getResponse();
        var disposition = ContentDisposition.parse(response.getHeader(HttpHeaders.CONTENT_DISPOSITION));
        assertThat(disposition.getType()).isEqualTo("attachment");
        assertThat(disposition.getFilename()).isEqualTo("运营数据统计报表.xlsx");

        try (var excel = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            var sheet = excel.getSheet("Sheet1");
            assertThat(sheet.getRow(1).getCell(1).getStringCellValue()).isEqualTo(begin + "至" + yesterday);
            assertThat(sheet.getRow(3).getCell(2).getNumericCellValue()).isEqualTo(60.50);
            assertThat(sheet.getRow(3).getCell(4).getNumericCellValue()).isEqualTo(0.5);
            assertThat(sheet.getRow(3).getCell(4).getCellStyle().getDataFormatString()).contains("%");
            assertThat(sheet.getRow(3).getCell(6).getNumericCellValue()).isEqualTo(2);
            assertThat(sheet.getRow(4).getCell(2).getNumericCellValue()).isEqualTo(2);
            assertThat(sheet.getRow(4).getCell(4).getNumericCellValue()).isEqualTo(30.25);
            for (int day = 0; day < 30; day++) {
                assertThat(sheet.getRow(7 + day).getCell(1).getStringCellValue())
                        .isEqualTo(begin.plusDays(day).toString());
            }
            for (int column = 2; column <= 6; column++) {
                assertThat(sheet.getRow(8).getCell(column).getNumericCellValue()).isZero();
            }
            assertThat(sheet.getRow(36).getCell(2).getNumericCellValue()).isEqualTo(40);
            assertThat(sheet.getRow(36).getCell(6).getNumericCellValue()).isEqualTo(2);
        }
    }
}
