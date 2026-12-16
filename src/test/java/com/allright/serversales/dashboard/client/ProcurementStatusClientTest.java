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

class ProcurementStatusClientTest {

    private MockRestServiceServer server;
    private ProcurementStatusClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://procurement");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new ProcurementStatusClient(builder.build());
    }

    @Test
    @DisplayName("상태 하나와 작성일 기간으로 1건만 요청하고 역할 헤더를 전달해 전체 건수를 읽는다")
    void count_sendsStatusPeriodAndRole_readsTotalElements() {
        server.expect(requestTo(containsString("/api/v1/procurement/purchase-orders")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-User-Role", "HQ_MANAGER"))
                .andExpect(queryParam("statuses", "CONFIRMED"))
                .andExpect(queryParam("from", "2026-12-02"))
                .andExpect(queryParam("to", "2026-12-08"))
                .andExpect(queryParam("size", "1"))
                .andRespond(withSuccess("""
                        {"content":[],"page":0,"size":1,"totalElements":9,"totalPages":9}
                        """, MediaType.APPLICATION_JSON));

        long count = client.count("HQ_MANAGER", "CONFIRMED",
                LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 8));

        assertThat(count).isEqualTo(9);
        server.verify();
    }
}
