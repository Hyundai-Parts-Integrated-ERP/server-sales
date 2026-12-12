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
        // commandId를 SO 번호로 고정해야 재시도해도 재고가 한 번만 예약됨
        ReserveRequest request = new ReserveRequest(
                "SO_RESERVE:" + order.getSoNumber(),
                "SALES_ORDER",
                order.getSoNumber(),
                performedBy,
                order.getLines().stream()
                        .map(line -> new Line(line.getSku(), order.getFromWarehouseCode(),
                                line.getQuantity()))
                        .toList());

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

    private record ReserveRequest(String commandId, String sourceType, String sourceNo,
                                  String performedBy, List<Line> lines) {}

    private record Line(String sku, String warehouseCode, int quantity) {}

    private record InventoryError(String code, List<ErrorResponse.FieldViolation> errors) {}
}
