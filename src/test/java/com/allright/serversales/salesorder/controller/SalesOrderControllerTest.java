package com.allright.serversales.salesorder.controller;

import com.allright.serversales.global.config.ClockConfig;
import com.allright.serversales.salesorder.client.ItemClient;
import com.allright.serversales.salesorder.client.WarehouseClient;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import com.allright.serversales.salesorder.service.SalesOrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SalesOrderController.class)
@Import({SalesOrderService.class, ClockConfig.class})
class SalesOrderControllerTest {

    private static final String URL = "/api/v1/sales/sales-orders/{soNumber}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SalesOrderRepository salesOrderRepository;

    @MockitoBean
    private ItemClient itemClient;

    @MockitoBean
    private WarehouseClient warehouseClient;

    private SalesOrder orderTo(String toWarehouseCode) {
        SalesOrder order = SalesOrder.request("SO-2026-0012", "WH-HQ-001", toWarehouseCode,
                LocalDate.of(2026, 12, 8), "메모", "key-1", "hash");
        order.addLine("OIL-FLT-001", "오일필터", 3200L, 2);
        return order;
    }

    @Test
    @DisplayName("지점은 자기 지점의 발주를 200으로 조회한다")
    void getDetail_ownBranch_ok() throws Exception {
        when(salesOrderRepository.findBySoNumber("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-001")));

        mockMvc.perform(get(URL, "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.soNumber").value("SO-2026-0012"))
                .andExpect(jsonPath("$.lines[0].lineNo").value(1));
    }

    @Test
    @DisplayName("다른 지점의 발주는 404 SALES_ORDER_NOT_FOUND로 응답한다")
    void getDetail_otherBranch_notFound() throws Exception {
        when(salesOrderRepository.findBySoNumber("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-002")));

        mockMvc.perform(get(URL, "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_FOUND"));
    }

    @Test
    @DisplayName("없는 SO 번호도 404 SALES_ORDER_NOT_FOUND로 응답한다")
    void getDetail_unknownNumber_notFound() throws Exception {
        when(salesOrderRepository.findBySoNumber("SO-2026-9999")).thenReturn(Optional.empty());

        mockMvc.perform(get(URL, "SO-2026-9999")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_FOUND"));
    }

    @Test
    @DisplayName("소속 헤더가 없으면 401 UNAUTHENTICATED로 응답한다")
    void getDetail_noTenancyHeaders_unauthorized() throws Exception {
        mockMvc.perform(get(URL, "SO-2026-0012"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}