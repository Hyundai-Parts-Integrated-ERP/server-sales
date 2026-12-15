package com.allright.serversales.dashboard.controller;

import com.allright.serversales.dashboard.dto.DashboardSummaryResponse;
import com.allright.serversales.dashboard.service.DashboardService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DashboardController.class)
class DashboardControllerTest {

    private static final String SUMMARY_URL = "/api/v1/sales/dashboard/summary";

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
}
