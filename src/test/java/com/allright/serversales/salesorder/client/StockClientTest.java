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

import java.net.SocketTimeoutException;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class StockClientTest {

    private static final String RESERVE_URL = "http://inventory/internal/stocks/reserve";
    private static final String RELEASE_URL = "http://inventory/internal/stocks/release";
    private static final String SHIP_RESERVED_URL = "http://inventory/internal/stocks/ship-reserved";
    private static final String INCREASE_URL = "http://inventory/internal/stocks/increase";
    private static final String AVAILABILITY_URL = "http://inventory/internal/stocks/availability";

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
    @DisplayName("재고 명령 조회가 200이면 이동 이력이 없는 예약도 반영된 것으로 판단한다")
    void isReservationCommitted_successWithEmptyMovements() {
        server.expect(requestTo("http://inventory/internal/stocks/commands/SO_RESERVE%3ASO-2026-0012"))
                .andRespond(withSuccess("{\"movementIds\":[],\"stocks\":[]}", MediaType.APPLICATION_JSON));

        assertThat(stockClient.isReservationCommitted("SO-2026-0012")).isTrue();
        server.verify();
    }

    @Test
    @DisplayName("Inventory가 미반영 코드를 돌려주면 같은 명령으로 재시도할 수 있다")
    void isReservationCommitted_notCommitted() {
        server.expect(requestTo("http://inventory/internal/stocks/commands/SO_RESERVE%3ASO-2026-0012"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"code":"STOCK_COMMAND_NOT_COMMITTED"}
                                """));

        assertThat(stockClient.isReservationCommitted("SO-2026-0012")).isFalse();
        server.verify();
    }

    @Test
    @DisplayName("다른 404는 예약 미반영으로 처리하지 않는다")
    void isReservationCommitted_unexpectedNotFound() {
        server.expect(requestTo("http://inventory/internal/stocks/commands/SO_RESERVE%3ASO-2026-0012"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"code":"NOT_FOUND"}
                                """));

        assertThatThrownBy(() -> stockClient.isReservationCommitted("SO-2026-0012"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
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

    @Test
    @DisplayName("SO 번호로 고정한 commandId와 출고 창고로 예약분 출고를 요청한다")
    void shipReserved_sendsFixedCommandIdAndFromWarehouse() {
        server.expect(requestTo(SHIP_RESERVED_URL))
                .andExpect(jsonPath("$.commandId").value("SO_SHIPMENT:SO-2026-0012"))
                .andExpect(jsonPath("$.sourceType").value("SALES_ORDER"))
                .andExpect(jsonPath("$.performedBy").value("BR003"))
                .andExpect(jsonPath("$.lines[0].sku").value("OIL-FLT-001"))
                .andExpect(jsonPath("$.lines[0].warehouseCode").value("WH-HQ-001"))
                .andExpect(jsonPath("$.lines[0].quantity").value(2))
                .andRespond(withSuccess("{\"movementIds\":[],\"stocks\":[]}", MediaType.APPLICATION_JSON));

        stockClient.shipReserved(order(), List.of(new StockClient.StockLine("OIL-FLT-001", 2)), "BR003");

        server.verify();
    }

    @Test
    @DisplayName("SO 번호로 고정한 commandId와 도착 지점 창고로 재고 증가를 요청한다")
    void increase_sendsFixedCommandIdAndToWarehouse() {
        server.expect(requestTo(INCREASE_URL))
                .andExpect(jsonPath("$.commandId").value("SO_RECEIPT:SO-2026-0012"))
                .andExpect(jsonPath("$.sourceType").value("SALES_ORDER"))
                .andExpect(jsonPath("$.performedBy").value("BR003"))
                .andExpect(jsonPath("$.lines[0].sku").value("OIL-FLT-001"))
                .andExpect(jsonPath("$.lines[0].warehouseCode").value("WH-BR-001"))
                .andExpect(jsonPath("$.lines[0].quantity").value(2))
                .andRespond(withSuccess("{\"movementIds\":[],\"stocks\":[]}", MediaType.APPLICATION_JSON));

        stockClient.increase(order(), "WH-BR-001", List.of(new StockClient.StockLine("OIL-FLT-001", 2)), "BR003");

        server.verify();
    }

    @Test
    @DisplayName("창고와 SKU 목록으로 가용 재고를 조회하고 SKU별 수량을 돌려받는다")
    void findAvailability_sendsWarehouseAndSkus_returnsStocks() {
        server.expect(requestTo(AVAILABILITY_URL))
                .andExpect(jsonPath("$.warehouseCode").value("WH-HQ-001"))
                .andExpect(jsonPath("$.skus[0]").value("OIL-FLT-001"))
                .andRespond(withSuccess("""
                        {"warehouseCode":"WH-HQ-001","stocks":[
                          {"sku":"OIL-FLT-001","currentQuantity":245,"reservedQuantity":5,"availableQuantity":240}
                        ]}""", MediaType.APPLICATION_JSON));

        List<StockAvailability> stocks =
                stockClient.findAvailability("WH-HQ-001", List.of("OIL-FLT-001"));

        assertThat(stocks).containsExactly(new StockAvailability("OIL-FLT-001", 245, 5, 240));
        server.verify();
    }

    @Test
    @DisplayName("가용 재고 조회가 서버 오류로 실패하면 연동 오류로 바꾼다")
    void findAvailability_serverError_upstreamUnavailable() {
        server.expect(requestTo(AVAILABILITY_URL))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> stockClient.findAvailability("WH-HQ-001", List.of("OIL-FLT-001")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
    }

    @Test
    @DisplayName("Inventory에 없는 창고면 창고를 찾을 수 없다는 오류로 바꾼다")
    void findAvailability_warehouseNotFound_notFound() {
        server.expect(requestTo(AVAILABILITY_URL))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"WAREHOUSE_NOT_FOUND\",\"message\":\"창고 없음\"}"));

        assertThatThrownBy(() -> stockClient.findAvailability("WH-NONE", List.of("OIL-FLT-001")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.WAREHOUSE_NOT_FOUND));
    }

    @Test
    @DisplayName("비활성 창고면 비활성 창고 오류로 바꾼다")
    void findAvailability_inactiveWarehouse_badRequest() {
        server.expect(requestTo(AVAILABILITY_URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"INACTIVE_WAREHOUSE\",\"message\":\"비활성\"}"));

        assertThatThrownBy(() -> stockClient.findAvailability("WH-OLD", List.of("OIL-FLT-001")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.INACTIVE_WAREHOUSE));
    }

    @Test
    @DisplayName("가용 재고 조회가 본문 없이 성공하면 연동 오류로 바꾼다")
    void findAvailability_emptyBody_upstreamUnavailable() {
        server.expect(requestTo(AVAILABILITY_URL))
                .andRespond(withSuccess());

        assertThatThrownBy(() -> stockClient.findAvailability("WH-HQ-001", List.of("OIL-FLT-001")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
    }

    @Test
    @DisplayName("받지 못한 수량의 예약 해제는 도착 입고와 같은 SO_RELEASE commandId로 요청한다")
    void releaseRemaining_sendsGivenQuantities() {
        server.expect(requestTo(RELEASE_URL))
                .andExpect(jsonPath("$.commandId").value("SO_RELEASE:SO-2026-0012"))
                .andExpect(jsonPath("$.lines[0].warehouseCode").value("WH-HQ-001"))
                .andExpect(jsonPath("$.lines[0].quantity").value(1))
                .andRespond(withSuccess("{\"movementIds\":[],\"stocks\":[]}", MediaType.APPLICATION_JSON));

        stockClient.releaseRemaining(order(), List.of(new StockClient.StockLine("OIL-FLT-001", 1)), "BR003");

        server.verify();
    }

    @Test
    @DisplayName("같은 commandId가 다른 내용으로 반영되어 있으면 STOCK_COMMAND_BUSY로 바꾼다")
    void shipReserved_commandReused_busy() {
        server.expect(requestTo(SHIP_RESERVED_URL))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"IDEMPOTENCY_KEY_REUSED\",\"message\":\"같은 명령 ID로 다른 요청이 들어왔습니다.\"}"));

        assertThatThrownBy(() -> stockClient.shipReserved(order(),
                List.of(new StockClient.StockLine("OIL-FLT-001", 1)), "BR003"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.STOCK_COMMAND_BUSY));
    }

    @Test
    @DisplayName("응답을 받지 못해 반영 여부를 모르면 STOCK_RESULT_PENDING으로 바꾼다")
    void increase_noResponse_pending() {
        server.expect(requestTo(INCREASE_URL))
                .andRespond(request -> {
                    throw new SocketTimeoutException("Read timed out");
                });

        assertThatThrownBy(() -> stockClient.increase(order(), "WH-BR-001",
                List.of(new StockClient.StockLine("OIL-FLT-001", 2)), "BR003"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.STOCK_RESULT_PENDING));
    }
}
