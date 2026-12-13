package com.allright.serversales.salesorder.client;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HttpWarehouseClientTest {

    private MockRestServiceServer server;
    private HttpWarehouseClient warehouseClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://inventory");
        server = MockRestServiceServer.bindTo(builder).build();
        warehouseClient = new HttpWarehouseClient(builder.build());
    }

    @Test
    @DisplayName("지점의 담당 본사 창고 코드를 Inventory에서 조회한다")
    void findSupplyWarehouseCode_found() {
        server.expect(requestTo("http://inventory/internal/warehouses/WH-BR-002"))
                .andRespond(withSuccess("""
                        {"code":"WH-BR-002","type":"BRANCH","supplyWarehouseCode":"WH-HQ-001","active":true}
                        """, MediaType.APPLICATION_JSON));

        Optional<String> result = warehouseClient.findSupplyWarehouseCode("WH-BR-002");

        assertThat(result).contains("WH-HQ-001");
    }

    @Test
    @DisplayName("없는 창고는 빈 값으로 돌려주고, 그 밖의 오류는 연동 오류로 바꾼다")
    void findSupplyWarehouseCode_notFoundAndFailure() {
        server.expect(requestTo("http://inventory/internal/warehouses/WH-BR-999"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo("http://inventory/internal/warehouses/WH-BR-001"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(warehouseClient.findSupplyWarehouseCode("WH-BR-999")).isEmpty();
        assertThatThrownBy(() -> warehouseClient.findSupplyWarehouseCode("WH-BR-001"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
    }

    @Test
    @DisplayName("응답 본문이 비어 있으면 연동 오류로 바꾼다")
    void findSupplyWarehouseCode_emptyBody() {
        server.expect(requestTo("http://inventory/internal/warehouses/WH-BR-001"))
                .andRespond(withSuccess());

        assertThatThrownBy(() -> warehouseClient.findSupplyWarehouseCode("WH-BR-001"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
    }
}
