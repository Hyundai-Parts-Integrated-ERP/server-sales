package com.allright.serversales.dashboard.controller;

import com.allright.serversales.dashboard.dto.response.BranchDashboardResponse;
import com.allright.serversales.dashboard.dto.response.DashboardChartsResponse;
import com.allright.serversales.dashboard.dto.response.DashboardSummaryResponse;
import com.allright.serversales.dashboard.dto.DashboardTodoType;
import com.allright.serversales.dashboard.dto.response.DashboardTodosResponse;
import com.allright.serversales.dashboard.service.DashboardService;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DashboardController.class)
class DashboardControllerTest {

    private static final String SUMMARY_URL = "/api/v1/sales/dashboard/summary";
    private static final String TODOS_URL = "/api/v1/sales/dashboard/todos";
    private static final String BRANCH_URL = "/api/v1/sales/dashboard/branch";
    private static final String CHARTS_URL = "/api/v1/sales/dashboard/charts";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardService dashboardService;

    @Test
    @DisplayName("본사 소속 헤더로 요청하면 발주 KPI를 200으로 응답한다")
    void getSummary_hq_ok() throws Exception {
        when(dashboardService.getSummary(any(), eq("HQ_MANAGER"))).thenReturn(new DashboardSummaryResponse(
                new DashboardSummaryResponse.Inventory(40, 4, 3, 2),
                new DashboardSummaryResponse.Procurement(4, 1),
                new DashboardSummaryResponse.Sales(1, 2),
                OffsetDateTime.parse("2026-12-08T09:00:00+09:00"),
                List.of()));

        mockMvc.perform(get(SUMMARY_URL)
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ")
                        .header("X-User-Role", "HQ_MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.procurement.inTransitCount").value(4))
                .andExpect(jsonPath("$.sales.requestedCount").value(1))
                .andExpect(jsonPath("$.sales.approvedCount").value(2))
                .andExpect(jsonPath("$.unavailableServices").isEmpty());
    }

    @Test
    @DisplayName("본사 소속 헤더로 할 일 목록을 요청하면 승인 대기, 입고 대기, 지연 탭을 200으로 응답한다")
    void getTodos_hq_ok() throws Exception {
        when(dashboardService.getTodos(any(), eq("HQ_MANAGER"), isNull())).thenReturn(new DashboardTodosResponse(
                List.of(new DashboardTodosResponse.SalesOrderTodo(
                        "SO-2026-0012", "WH-BR-001", "강남점", "오일 필터 외 1건", LocalDate.of(2026, 12, 8))),
                List.of(new DashboardTodosResponse.SalesOrderTodo(
                        "SO-2026-0015", "WH-BR-002", "서초점", "브레이크 패드", LocalDate.of(2026, 12, 10))),
                List.of(new DashboardTodosResponse.DelayedTodo(
                        DashboardTodosResponse.DelayedType.SALES_ORDER, "SO-2026-0009", "강남점", 3)),
                List.of()));

        mockMvc.perform(get(TODOS_URL)
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ")
                        .header("X-User-Role", "HQ_MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalPending[0].soNumber").value("SO-2026-0012"))
                .andExpect(jsonPath("$.approvalPending[0].toWarehouseCode").value("WH-BR-001"))
                .andExpect(jsonPath("$.approvalPending[0].branchName").value("강남점"))
                .andExpect(jsonPath("$.approvalPending[0].summary").value("오일 필터 외 1건"))
                .andExpect(jsonPath("$.approvalPending[0].date").value("2026-12-08"))
                .andExpect(jsonPath("$.receiptPending[0].soNumber").value("SO-2026-0015"))
                .andExpect(jsonPath("$.receiptPending[0].date").value("2026-12-10"))
                .andExpect(jsonPath("$.delayed[0].type").value("SALES_ORDER"))
                .andExpect(jsonPath("$.delayed[0].no").value("SO-2026-0009"))
                .andExpect(jsonPath("$.delayed[0].counterpart").value("강남점"))
                .andExpect(jsonPath("$.delayed[0].delayDays").value(3))
                .andExpect(jsonPath("$.unavailableServices").isEmpty());
    }

    @Test
    @DisplayName("type 쿼리를 보내면 그 값을 서비스에 넘기고 요청하지 않은 탭은 null로 응답한다")
    void getTodos_typeParam_passedToService() throws Exception {
        when(dashboardService.getTodos(any(), eq("HQ_MANAGER"), eq(DashboardTodoType.DELAYED)))
                .thenReturn(new DashboardTodosResponse(null, null, List.of(), List.of()));

        mockMvc.perform(get(TODOS_URL)
                        .param("type", "DELAYED")
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ")
                        .header("X-User-Role", "HQ_MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalPending").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.delayed").isEmpty());
    }

    @Test
    @DisplayName("지점 소속 헤더로 지점 운영 요약을 요청하면 200으로 응답한다")
    void getBranchSummary_branch_ok() throws Exception {
        when(dashboardService.getBranchSummary(any(), eq(LocalDate.of(2026, 12, 1)), eq(LocalDate.of(2026, 12, 8))))
                .thenReturn(new BranchDashboardResponse(
                        2L, 1L, 2, 7, 1240000, OffsetDateTime.parse("2026-12-08T09:00:00+09:00"), List.of()));

        mockMvc.perform(get(BRANCH_URL)
                        .param("from", "2026-12-01")
                        .param("to", "2026-12-08")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lowStockSkuCount").value(2))
                .andExpect(jsonPath("$.outOfStockSkuCount").value(1))
                .andExpect(jsonPath("$.awaitingReceiptCount").value(2))
                .andExpect(jsonPath("$.receivedOrderCount").value(7))
                .andExpect(jsonPath("$.receivedSupplyAmount").value(1240000))
                .andExpect(jsonPath("$.unavailableServices").isEmpty());
    }

    @Test
    @DisplayName("days를 생략하면 7일로 차트를 조회해 입출고와 상태별 건수를 200으로 응답한다")
    void getCharts_hq_defaultsToSevenDays() throws Exception {
        when(dashboardService.getCharts(any(), eq("HQ_MANAGER"), eq(7))).thenReturn(new DashboardChartsResponse(
                List.of(new DashboardChartsResponse.DailyMovement(LocalDate.of(2026, 12, 8), 5, 2)),
                Map.of(SalesOrderStatus.REQUESTED, 3L),
                Map.of("CONFIRMED", 4L),
                List.of()));

        mockMvc.perform(get(CHARTS_URL)
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ")
                        .header("X-User-Role", "HQ_MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyMovements[0].date").value("2026-12-08"))
                .andExpect(jsonPath("$.dailyMovements[0].inbound").value(5))
                .andExpect(jsonPath("$.dailyMovements[0].outbound").value(2))
                .andExpect(jsonPath("$.salesOrderStatus.REQUESTED").value(3))
                .andExpect(jsonPath("$.purchaseOrderStatus.CONFIRMED").value(4))
                .andExpect(jsonPath("$.unavailableServices").isEmpty());
    }

    @Test
    @DisplayName("type이 정의되지 않은 값이면 400으로 응답한다")
    void getTodos_unknownType_badRequest() throws Exception {
        mockMvc.perform(get(TODOS_URL)
                        .param("type", "UNKNOWN")
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ")
                        .header("X-User-Role", "HQ_MANAGER"))
                .andExpect(status().isBadRequest());
    }
}
