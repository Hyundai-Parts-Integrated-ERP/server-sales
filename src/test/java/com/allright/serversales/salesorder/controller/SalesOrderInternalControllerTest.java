package com.allright.serversales.salesorder.controller;

import com.allright.serversales.global.auth.AuthHeaders;
import com.allright.serversales.global.config.ClockConfig;
import com.allright.serversales.salesorder.client.ItemClient;
import com.allright.serversales.salesorder.client.StockClient;
import com.allright.serversales.salesorder.client.WarehouseClient;
import com.allright.serversales.salesorder.dto.response.SalesOrderActivityResponse;
import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import com.allright.serversales.salesorder.service.SalesOrderActivityService;
import com.allright.serversales.salesorder.service.SalesOrderApprovalTransactions;
import com.allright.serversales.salesorder.service.SalesOrderCreationTransactions;
import com.allright.serversales.salesorder.service.SalesOrderReceiptAttemptService;
import com.allright.serversales.salesorder.service.SalesOrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SalesOrderInternalController.class, properties = "internal.token=test-internal-token")
@Import({SalesOrderService.class, ClockConfig.class})
class SalesOrderInternalControllerTest {

    private static final String SUMMARY_URL = "/internal/sales-orders/summary";
    private static final String ACTIVITIES_URL = "/internal/sales-orders/activities";
    private static final String TEST_TOKEN = "test-internal-token";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SalesOrderRepository salesOrderRepository;

    @MockitoBean
    private ItemClient itemClient;

    @MockitoBean
    private WarehouseClient warehouseClient;

    @MockitoBean
    private StockClient stockClient;

    @MockitoBean
    private SalesOrderReceiptAttemptService receiptAttemptService;

    @MockitoBean
    private SalesOrderApprovalTransactions approvalTransactions;

    @MockitoBean
    private SalesOrderCreationTransactions creationTransactions;

    @MockitoBean
    private SalesOrderActivityService salesOrderActivityService;

    @Test
    @DisplayName("활동 조회에서 내부 토큰이 없거나 일치하지 않으면 401로 응답한다")
    void getRecentActivities_invalidToken_unauthorized() throws Exception {
        mockMvc.perform(get(ACTIVITIES_URL).param("employeeNumber", "HQ001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        mockMvc.perform(get(ACTIVITIES_URL)
                        .header(AuthHeaders.INTERNAL_TOKEN, "wrong-token")
                        .param("employeeNumber", "HQ001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(salesOrderActivityService);
    }

    @Test
    @DisplayName("내부 토큰이 일치해도 사번이 없거나 공백 또는 30자 초과면 400으로 응답한다")
    void getRecentActivities_invalidEmployeeNumber_badRequest() throws Exception {
        mockMvc.perform(get(ACTIVITIES_URL).header(AuthHeaders.INTERNAL_TOKEN, TEST_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        for (String employeeNumber : List.of(" ", "A".repeat(31))) {
            mockMvc.perform(get(ACTIVITIES_URL)
                            .header(AuthHeaders.INTERNAL_TOKEN, TEST_TOKEN)
                            .param("employeeNumber", employeeNumber))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }

        verifyNoInteractions(salesOrderActivityService);
    }

    @Test
    @DisplayName("유효한 내부 요청은 합의한 네 필드로 SO 활동을 응답한다")
    void getRecentActivities_validRequest_ok() throws Exception {
        when(salesOrderActivityService.getRecentActivities("HQ001")).thenReturn(List.of(
                new SalesOrderActivityResponse("SO", "SO-2026-0001", "APPROVED",
                        OffsetDateTime.parse("2026-12-21T15:30:00+09:00"))));

        mockMvc.perform(get(ACTIVITIES_URL)
                        .header(AuthHeaders.INTERNAL_TOKEN, TEST_TOKEN)
                        .param("employeeNumber", "HQ001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderType").value("SO"))
                .andExpect(jsonPath("$[0].orderNumber").value("SO-2026-0001"))
                .andExpect(jsonPath("$[0].action").value("APPROVED"))
                .andExpect(jsonPath("$[0].occurredAt").isString())
                .andExpect(jsonPath("$[0].historyId").doesNotExist());
    }

    @Test
    @DisplayName("내부 KPI는 소속 헤더 없이 지점의 건수를 200으로 응답한다")
    void getBranchKpi_withoutTenancyHeaders_ok() throws Exception {
        when(salesOrderRepository.countKpi(eq("WH-BR-001"), any()))
                .thenReturn(new SalesOrderKpiCount(1, 2, 1, 0, 0, 0));

        mockMvc.perform(get(SUMMARY_URL).param("branchCode", "WH-BR-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedCount").value(2));
    }

    @Test
    @DisplayName("branchCode가 빈 값이면 400 VALIDATION_ERROR로 응답한다")
    void getBranchKpi_blankBranchCode_badRequest() throws Exception {
        mockMvc.perform(get(SUMMARY_URL).param("branchCode", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("branchCode가 없으면 400 VALIDATION_ERROR로 응답한다")
    void getBranchKpi_missingBranchCode_badRequest() throws Exception {
        mockMvc.perform(get(SUMMARY_URL))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
