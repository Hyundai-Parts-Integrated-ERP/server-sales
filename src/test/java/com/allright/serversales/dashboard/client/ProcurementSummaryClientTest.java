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
        client = new ProcurementSummaryClient(builder.build(), "test-internal-token");
    }

    @Test
    @DisplayName("내부 토큰으로 구매 KPI를 조회하고 진행 중과 지연 건수를 기존 응답에 매핑한다")
    void getSummary_sendsInternalTokenAndMapsKpi() {
        server.expect(requestTo("http://procurement/internal/purchase-orders/summary"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Token", "test-internal-token"))
                .andRespond(withSuccess("""
                        {"inProgressCount":4,"arrivingWithin7DaysCount":2,"delayedCount":1,"draftCount":3,
                         "statusCounts":{"DRAFT":3,"CONFIRMED":4,"RECEIVED":2,"CANCELED":0},"delayed":[]}
                        """, MediaType.APPLICATION_JSON));

        DashboardSummaryResponse.Procurement result = client.getSummary();

        assertThat(result).isEqualTo(new DashboardSummaryResponse.Procurement(4, 1));
        server.verify();
    }
}
