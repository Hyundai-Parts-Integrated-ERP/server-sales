package com.allright.serversales.salesorder.client;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.global.exception.ErrorResponse;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;

@Component
@RequiredArgsConstructor
public class StockClient {

    private static final String SO_RESERVE = "SO_RESERVE:";
    private static final String SO_RELEASE = "SO_RELEASE:";
    private static final String SO_SHIPMENT = "SO_SHIPMENT:";
    private static final String SO_RECEIPT = "SO_RECEIPT:";

    private final RestClient inventoryRestClient;

    public boolean isReservationCommitted(String soNumber) {
        try {
            inventoryRestClient.get()
                    .uri("/internal/stocks/commands/{commandId}", SO_RESERVE + soNumber)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.NotFound e) {
            InventoryError error = e.getResponseBodyAs(InventoryError.class);
            if (error != null && "STOCK_COMMAND_NOT_COMMITTED".equals(error.code())) {
                return false;
            }
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        } catch (RestClientException e) {
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        }
    }

    public void reserve(SalesOrder order, String performedBy) {
        StockCommandRequest request = buildRequest(order, SO_RESERVE, order.getFromWarehouseCode(), performedBy);

        try {
            inventoryRestClient.post()
                    .uri("/internal/stocks/reserve")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.Conflict e) {
            // 재고 부족만 사용자에게 알림. 어느 라인이 부족한지 그대로 전달
            InventoryError error = e.getResponseBodyAs(InventoryError.class);
            if (error != null && "INSUFFICIENT_STOCK".equals(error.code())) {
                throw new BusinessException(SalesOrderErrorCode.INSUFFICIENT_STOCK,
                        error.errors() == null ? List.of() : error.errors());
            }
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        } catch (RestClientException e) {
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        }
    }

    public void release(SalesOrder order, String performedBy) {
        StockCommandRequest request = buildRequest(order, SO_RELEASE, order.getFromWarehouseCode(), performedBy);

        try {
            inventoryRestClient.post()
                    .uri("/internal/stocks/release")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            // 해제는 재고 부족으로 거부되지 않으므로 모든 실패를 연동 오류로 처리함
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        }
    }

    // 도착 입고: 출고 창고에서 받은 수량만큼 현재고와 예약을 함께 줄임. commandId가 SO 번호로 고정이라 재시도해도 한 번만 반영됨
    public void shipReserved(SalesOrder order, List<StockLine> lines, String performedBy) {
        sendReceiptCommand("/internal/stocks/ship-reserved",
                buildRequest(order, SO_SHIPMENT, order.getFromWarehouseCode(), lines, performedBy));
    }

    // 도착 입고: 받지 못한 수량만큼 남은 예약을 풂
    public void releaseRemaining(SalesOrder order, List<StockLine> lines, String performedBy) {
        sendReceiptCommand("/internal/stocks/release",
                buildRequest(order, SO_RELEASE, order.getFromWarehouseCode(), lines, performedBy));
    }

    // 도착 입고: 받은 수량만큼 수신 창고 재고를 늘림
    public void increase(SalesOrder order, String warehouseCode, List<StockLine> lines, String performedBy) {
        sendReceiptCommand("/internal/stocks/increase",
                buildRequest(order, SO_RECEIPT, warehouseCode, lines, performedBy));
    }

    private void sendReceiptCommand(String uri, StockCommandRequest request) {
        try {
            inventoryRestClient.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            InventoryError error = e.getResponseBodyAs(InventoryError.class);
            String code = error == null ? null : error.code();
            // 같은 commandId가 다른 수량으로 이미 반영됐거나 같은 재고 행을 다른 요청이 처리 중임
            if ("IDEMPOTENCY_KEY_REUSED".equals(code) || "CONCURRENT_MODIFICATION".equals(code)) {
                throw new BusinessException(SalesOrderErrorCode.STOCK_COMMAND_BUSY, e);
            }
            if ("INACTIVE_WAREHOUSE".equals(code)) {
                throw new BusinessException(SalesOrderErrorCode.INACTIVE_WAREHOUSE, e);
            }
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        } catch (ResourceAccessException e) {
            // 타임아웃이면 Inventory가 반영했는지 알 수 없음. 같은 요청으로 다시 보내면 commandId로 한 번만 반영됨
            throw new BusinessException(SalesOrderErrorCode.STOCK_RESULT_PENDING, e);
        } catch (RestClientException e) {
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        }
    }


    // 조회만 하므로 commandId 없이 호출함. 재고 행이 없는 SKU도 Inventory가 0으로 채워 돌려줌
    public List<StockAvailability> findAvailability(String warehouseCode, List<String> skus) {
        try {
            AvailabilityResponse response = inventoryRestClient.post()
                    .uri("/internal/stocks/availability")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new AvailabilityRequest(warehouseCode, skus))
                    .retrieve()
                    .body(AvailabilityResponse.class);

            // 본문이 없으면 재고를 알 수 없으므로 0으로 보여주지 않고 장애로 처리함
            if (response == null || response.stocks() == null) {
                throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE);
            }
            return response.stocks();
        } catch (HttpClientErrorException e) {
            // 본사가 직접 고를 수 있는 창고 값 문제만 구분해서 알림. 나머지 4xx는 우리 쪽 요청 오류라 연동 오류로 처리함
            InventoryError error = e.getResponseBodyAs(InventoryError.class);
            if (error != null && "WAREHOUSE_NOT_FOUND".equals(error.code())) {
                throw new BusinessException(SalesOrderErrorCode.WAREHOUSE_NOT_FOUND);
            }
            if (error != null && "INACTIVE_WAREHOUSE".equals(error.code())) {
                throw new BusinessException(SalesOrderErrorCode.INACTIVE_WAREHOUSE);
            }
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        } catch (RestClientException e) {
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        }
    }

    // commandId를 SO 번호로 고정해야 재시도해도 재고가 한 번만 반영됨
    private StockCommandRequest buildRequest(SalesOrder order, String commandPrefix,
                                             String warehouseCode, String performedBy) {
        return buildRequest(order, commandPrefix, warehouseCode,
                order.getLines().stream().map(line -> new StockLine(line.getSku(), line.getQuantity())).toList(),
                performedBy);
    }

    private StockCommandRequest buildRequest(SalesOrder order, String commandPrefix, String warehouseCode,
                                             List<StockLine> lines, String performedBy) {
        return new StockCommandRequest(
                commandPrefix + order.getSoNumber(),
                "SALES_ORDER",
                order.getSoNumber(),
                performedBy,
                lines.stream()
                        .map(line -> new Line(line.sku(), warehouseCode, line.quantity()))
                        .toList());
    }

    // 라인별로 재고에 반영할 수량
    public record StockLine(String sku, int quantity) {
    }

    private record StockCommandRequest(String commandId, String sourceType, String sourceNo,
                                       String performedBy, List<Line> lines) {
    }

    private record Line(String sku, String warehouseCode, int quantity) {
    }

    private record AvailabilityRequest(String warehouseCode, List<String> skus) {
    }

    private record AvailabilityResponse(List<StockAvailability> stocks) {
    }

    private record InventoryError(String code, List<ErrorResponse.FieldViolation> errors) {
    }
}
