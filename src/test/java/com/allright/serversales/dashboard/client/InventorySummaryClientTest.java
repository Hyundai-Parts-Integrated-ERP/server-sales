package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.response.DashboardSummaryResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class InventorySummaryClientTest {

    private MockRestServiceServer server;
    private InventorySummaryClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://inventory");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new InventorySummaryClient(builder.build());
    }

    @Test
    @DisplayName("지점 코드 없이 Inventory 재고 KPI를 조회해 전체 창고 값을 받는다")
    void getSummary_readsAllWarehouses() {
        server.expect(requestTo("http://inventory/internal/stocks/summary"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"totalSku":40,"lowStockCount":4,"outOfStockCount":3,"adjustmentCountLast7Days":2}
                        """, MediaType.APPLICATION_JSON));

        DashboardSummaryResponse.Inventory result = client.getSummary();

        assertThat(result).isEqualTo(new DashboardSummaryResponse.Inventory(40, 4, 3, 2));
        server.verify();
    }

    @Test
    @DisplayName("지점 코드를 쿼리로 보내 그 지점 창고의 재고 KPI를 받는다")
    void getSummary_withBranchCode_readsBranchWarehouse() {
        server.expect(requestTo("http://inventory/internal/stocks/summary?branchCode=WH-BR-001"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"totalSku":12,"lowStockCount":2,"outOfStockCount":1,"adjustmentCountLast7Days":0}
                        """, MediaType.APPLICATION_JSON));

        DashboardSummaryResponse.Inventory result = client.getSummary("WH-BR-001");

        assertThat(result).isEqualTo(new DashboardSummaryResponse.Inventory(12, 2, 1, 0));
        server.verify();
    }
}
