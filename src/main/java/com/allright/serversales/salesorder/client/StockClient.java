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
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;

@Component
@RequiredArgsConstructor
public class StockClient {

    private final RestClient inventoryRestClient;

    public void reserve(SalesOrder order, String performedBy) {
        StockCommandRequest request = buildRequest(order, "SO_RESERVE:", performedBy);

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
        StockCommandRequest request = buildRequest(order, "SO_RELEASE:", performedBy);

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

    // commandId를 SO 번호로 고정해야 재시도해도 재고가 한 번만 반영됨
    private StockCommandRequest buildRequest(SalesOrder order, String commandPrefix, String performedBy) {
        return new StockCommandRequest(
                commandPrefix + order.getSoNumber(),
                "SALES_ORDER",
                order.getSoNumber(),
                performedBy,
                order.getLines().stream()
                        .map(line -> new Line(line.getSku(), order.getFromWarehouseCode(),
                                line.getQuantity()))
                        .toList());
    }

    private record StockCommandRequest(String commandId, String sourceType, String sourceNo,
                                       String performedBy, List<Line> lines) {}

    private record Line(String sku, String warehouseCode, int quantity) {}

    private record InventoryError(String code, List<ErrorResponse.FieldViolation> errors) {}
}
