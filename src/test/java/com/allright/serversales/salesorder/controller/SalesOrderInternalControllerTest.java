package com.allright.serversales.salesorder.controller;

import com.allright.serversales.global.config.ClockConfig;
import com.allright.serversales.salesorder.client.ItemClient;
import com.allright.serversales.salesorder.client.StockClient;
import com.allright.serversales.salesorder.client.WarehouseClient;
import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import com.allright.serversales.salesorder.service.SalesOrderApprovalTransactions;
import com.allright.serversales.salesorder.service.SalesOrderReceiptAttemptService;
import com.allright.serversales.salesorder.service.SalesOrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SalesOrderInternalController.class)
@Import({SalesOrderService.class, ClockConfig.class})
class SalesOrderInternalControllerTest {

    private static final String SUMMARY_URL = "/internal/sales-orders/summary";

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
