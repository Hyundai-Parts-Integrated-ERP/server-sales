package com.allright.serversales.dashboard.client;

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

class WarehouseNameClientTest {

    private MockRestServiceServer server;
    private WarehouseNameClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://inventory");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new WarehouseNameClient(builder.build());
    }

    @Test
    @DisplayName("창고 코드로 Inventory에서 창고 이름을 조회한다")
    void getName_readsName() {
        server.expect(requestTo("http://inventory/internal/warehouses/WH-BR-001"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"code":"WH-BR-001","name":"강남점","type":"BRANCH","supplyWarehouseCode":"WH-HQ-001","active":true}
                        """, MediaType.APPLICATION_JSON));

        String result = client.getName("WH-BR-001");

        assertThat(result).isEqualTo("강남점");
        server.verify();
    }
}
