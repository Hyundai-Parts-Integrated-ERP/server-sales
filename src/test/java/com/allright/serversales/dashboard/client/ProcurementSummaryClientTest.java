package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.DashboardSummaryResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ProcurementSummaryClientTest {

    private MockRestServiceServer server;
    private ProcurementSummaryClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://procurement");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new ProcurementSummaryClient(builder.build());
    }

    @Test
    @DisplayName("역할 헤더를 보내 구매 KPI를 조회하고 도착 예정과 지연 건수만 받는다")
    void getSummary_sendsRoleAndReadsTwoFields() {
        server.expect(requestTo("http://procurement/api/v1/procurement/purchase-orders/summary"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-User-Role", "HQ_MANAGER"))
                .andRespond(withSuccess("""
                        {"activeCount":9,"draftCount":3,"inTransitCount":4,"delayedCount":1}
                        """, MediaType.APPLICATION_JSON));

        DashboardSummaryResponse.Procurement result = client.getSummary("HQ_MANAGER");

        assertThat(result).isEqualTo(new DashboardSummaryResponse.Procurement(4, 1));
        server.verify();
    }
}
