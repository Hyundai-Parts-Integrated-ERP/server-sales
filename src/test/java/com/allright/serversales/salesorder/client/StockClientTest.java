package com.allright.serversales.salesorder.client;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class StockClientTest {

    private static final String RESERVE_URL = "http://inventory/internal/stocks/reserve";
    private static final String RELEASE_URL = "http://inventory/internal/stocks/release";

    private MockRestServiceServer server;
    private StockClient stockClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://inventory");
        server = MockRestServiceServer.bindTo(builder).build();
        stockClient = new StockClient(builder.build());
    }

    private SalesOrder order() {
        SalesOrder order = SalesOrder.request("SO-2026-0012", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, LocalDate.of(2026, 12, 15),
                "BR003", "메모", "key-1", "hash");
        order.addLine("OIL-FLT-001", "오일필터", 3200L, 2);
        return order;
    }

    @Test
    @DisplayName("SO 번호로 고정한 commandId와 출고 창고로 예약을 요청한다")
    void reserve_sendsFixedCommandIdAndFromWarehouse() {
        server.expect(requestTo(RESERVE_URL))
                .andExpect(jsonPath("$.commandId").value("SO_RESERVE:SO-2026-0012"))
                .andExpect(jsonPath("$.sourceType").value("SALES_ORDER"))
                .andExpect(jsonPath("$.performedBy").value("HQ002"))
                .andExpect(jsonPath("$.lines[0].sku").value("OIL-FLT-001"))
                .andExpect(jsonPath("$.lines[0].warehouseCode").value("WH-HQ-001"))
                .andExpect(jsonPath("$.lines[0].quantity").value(2))
                .andRespond(withSuccess("{\"stocks\":[]}", MediaType.APPLICATION_JSON));

        stockClient.reserve(order(), "HQ002");

        server.verify();
    }

    @Test
    @DisplayName("Inventory의 재고 부족 응답을 부족 라인과 함께 INSUFFICIENT_STOCK으로 바꾼다")
    void reserve_insufficientStock() {
        server.expect(requestTo(RESERVE_URL))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"code":"INSUFFICIENT_STOCK","message":"가용 재고가 부족합니다.",
                                 "errors":[{"field":"OIL-FLT-001@WH-HQ-001","reason":"부족"}]}
                                """));

        assertThatThrownBy(() -> stockClient.reserve(order(), "HQ002"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.INSUFFICIENT_STOCK);
                    assertThat(e.getErrors()).extracting("field").containsExactly("OIL-FLT-001@WH-HQ-001");
                });
    }

    @Test
    @DisplayName("재고 부족이 아닌 409는 연동 오류로 바꾼다")
    void reserve_otherConflict_upstreamUnavailable() {
        server.expect(requestTo(RESERVE_URL))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"IDEMPOTENCY_KEY_REUSED\",\"message\":\"중복\"}"));

        assertThatThrownBy(() -> stockClient.reserve(order(), "HQ002"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
    }

    @Test
    @DisplayName("SO 번호로 고정한 commandId와 출고 창고로 예약 해제를 요청한다")
    void release_sendsFixedCommandIdAndFromWarehouse() {
        server.expect(requestTo(RELEASE_URL))
                .andExpect(jsonPath("$.commandId").value("SO_RELEASE:SO-2026-0012"))
                .andExpect(jsonPath("$.sourceType").value("SALES_ORDER"))
                .andExpect(jsonPath("$.performedBy").value("HQ002"))
                .andExpect(jsonPath("$.lines[0].sku").value("OIL-FLT-001"))
                .andExpect(jsonPath("$.lines[0].warehouseCode").value("WH-HQ-001"))
                .andExpect(jsonPath("$.lines[0].quantity").value(2))
                .andRespond(withSuccess("{\"stocks\":[]}", MediaType.APPLICATION_JSON));

        stockClient.release(order(), "HQ002");

        server.verify();
    }
}
