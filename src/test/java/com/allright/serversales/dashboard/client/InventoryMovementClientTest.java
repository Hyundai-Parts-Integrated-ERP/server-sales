package com.allright.serversales.dashboard.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class InventoryMovementClientTest {

    private MockRestServiceServer server;
    private InventoryMovementClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://inventory");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new InventoryMovementClient(builder.build());
    }

    @Test
    @DisplayName("하루치 입고와 출고 이력을 본사 소속으로 1건씩 요청하고 전체 건수를 읽는다")
    void countMovements_sendsHqTenancyAndReadsTotalElements() {
        server.expect(requestTo(containsString("/api/v1/inventory/stock-movements")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Tenancy-Type", "HQ"))
                .andExpect(header("X-Tenancy-Code", "HQ"))
                .andExpect(queryParam("types", "INBOUND"))
                .andExpect(queryParam("from", "2026-12-08"))
                .andExpect(queryParam("to", "2026-12-08"))
                .andExpect(queryParam("size", "1"))
                .andRespond(withSuccess("""
                        {"content":[],"page":0,"size":1,"totalElements":12,"totalPages":12}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("/api/v1/inventory/stock-movements")))
                .andExpect(queryParam("types", "OUTBOUND"))
                .andRespond(withSuccess("""
                        {"content":[],"page":0,"size":1,"totalElements":7,"totalPages":7}
                        """, MediaType.APPLICATION_JSON));

        LocalDate day = LocalDate.of(2026, 12, 8);

        assertThat(client.countInbound(day)).isEqualTo(12);
        assertThat(client.countOutbound(day)).isEqualTo(7);
        server.verify();
    }
}
