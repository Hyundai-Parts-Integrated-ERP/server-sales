package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.response.DashboardTodosResponse;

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

class ProcurementTodoClientTest {

    private MockRestServiceServer server;
    private ProcurementTodoClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://procurement");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new ProcurementTodoClient(new ProcurementSummaryClient(builder.build(), "test-internal-token"));
    }

    @Test
    @DisplayName("내부 요약의 지연 주문을 본사 할 일 형식으로 매핑한다")
    void findDelayedOrders_mapsInternalSummary() {
        server.expect(requestTo("http://procurement/internal/purchase-orders/summary"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Token", "test-internal-token"))
                .andRespond(withSuccess("""
                        {"inProgressCount":1,"arrivingWithin7DaysCount":0,"delayedCount":1,"draftCount":0,
                         "statusCounts":{"DRAFT":0,"CONFIRMED":1,"RECEIVED":0,"CANCELED":0},
                         "delayed":[{"poNo":"PO-2026-0003","vendorName":"한빛상사",
                                     "expectedDate":"2026-12-01","delayDays":7}]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.findDelayedOrders()).containsExactly(
                new DashboardTodosResponse.DelayedTodo(
                        DashboardTodosResponse.DelayedType.PURCHASE_ORDER, "PO-2026-0003", "한빛상사", 7));
        server.verify();
    }
}
