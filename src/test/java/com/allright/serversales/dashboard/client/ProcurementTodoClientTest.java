package com.allright.serversales.dashboard.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ProcurementTodoClientTest {

    private MockRestServiceServer server;
    private ProcurementTodoClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://procurement");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new ProcurementTodoClient(builder.build());
    }

    @Test
    @DisplayName("확정 구매 주문을 도착 예정일 빠른 순 7건으로 요청하고 역할 헤더를 전달한다")
    void findConfirmedOrders_sendsFilterAndReadsContent() {
        server.expect(requestTo(containsString("/api/v1/procurement/purchase-orders")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-User-Role", "HQ_MANAGER"))
                .andExpect(queryParam("statuses", "CONFIRMED"))
                .andExpect(queryParam("sort", "expectedDate,asc"))
                .andExpect(queryParam("size", "7"))
                .andExpect(queryParam("from", "2025-12-09"))
                .andExpect(queryParam("to", "2026-12-08"))
                .andRespond(withSuccess("""
                        {"content":[{"poNumber":"PO-2026-0003","vendorCode":"V001","vendorName":"한빛상사",
                        "status":"CONFIRMED","expectedDate":"2026-12-01","totalAmount":100000}],
                        "page":0,"size":7,"totalElements":1,"totalPages":1}
                        """, MediaType.APPLICATION_JSON));

        List<ProcurementTodoClient.PurchaseOrderItem> result = client.findConfirmedOrders(
                "HQ_MANAGER", LocalDate.of(2025, 12, 9), LocalDate.of(2026, 12, 8));

        assertThat(result).containsExactly(
                new ProcurementTodoClient.PurchaseOrderItem("PO-2026-0003", "한빛상사", LocalDate.of(2026, 12, 1)));
        server.verify();
    }
}
