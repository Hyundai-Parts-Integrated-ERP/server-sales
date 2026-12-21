package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.response.DashboardChartsResponse.DailyMovement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class InventoryMovementClientTest {

    private static final LocalDate FROM = LocalDate.of(2026, 12, 7);
    private static final LocalDate TO = LocalDate.of(2026, 12, 8);
    private static final String URL = "http://inventory/internal/stocks/movements/daily?from=2026-12-07&to=2026-12-08";

    private MockRestServiceServer server;
    private InventoryMovementClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://inventory");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new InventoryMovementClient(builder.build());
    }

    @Test
    @DisplayName("기간의 일별 입출고 이력 건수를 내부 API 한 번으로 조회한다")
    void getDailyMovements_readsAllDaysFromOneRequest() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"days":[
                          {"date":"2026-12-07","inbound":0,"outbound":0},
                          {"date":"2026-12-08","inbound":12,"outbound":7}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.getDailyMovements(FROM, TO)).containsExactly(
                new DailyMovement(FROM, 0, 0), new DailyMovement(TO, 12, 7));
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"days\":[{\"date\":\"2026-12-07\",\"inbound\":0,\"outbound\":0}]}",
            "{\"days\":[{\"date\":\"2026-12-07\",\"inbound\":0},"
                    + "{\"date\":\"2026-12-08\",\"inbound\":0,\"outbound\":0}]}",
            "{\"days\":[{\"date\":\"2026-12-08\",\"inbound\":0,\"outbound\":0},"
                    + "{\"date\":\"2026-12-09\",\"inbound\":0,\"outbound\":0}]}"
    })
    @DisplayName("집계 일자 또는 건수가 빠진 응답은 실패로 처리한다")
    void getDailyMovements_rejectsIncompleteResponses(String body) {
        server.expect(requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getDailyMovements(FROM, TO)).isInstanceOf(RestClientException.class);
        server.verify();
    }
}
