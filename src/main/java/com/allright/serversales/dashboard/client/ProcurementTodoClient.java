package com.allright.serversales.dashboard.client;

import com.allright.serversales.global.auth.AuthHeaders;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.util.List;

@Component
@RequiredArgsConstructor
public class ProcurementTodoClient {

    private final RestClient procurementRestClient;

    public List<PurchaseOrderItem> findConfirmedOrders(String role, LocalDate from, LocalDate to) {
        PurchaseOrderPage page = procurementRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/procurement/purchase-orders")
                        .queryParam("statuses", "CONFIRMED")
                        // 도착 예정일이 빠른 순으로 7건만 받으면 가장 많이 지연된 건이 앞에 옴
                        .queryParam("sort", "expectedDate,asc")
                        .queryParam("size", 7)
                        .queryParam("from", from)
                        .queryParam("to", to)
                        .build())
                // Procurement가 이 헤더로 본사 권한을 다시 검사함
                .header(AuthHeaders.ROLE, role)
                .retrieve()
                .body(PurchaseOrderPage.class);
        // 본문이 비면 null로 돌려줘 호출 측이 실패로 다루게 함
        return page == null ? null : page.content();
    }

    public record PurchaseOrderItem(String poNumber, String vendorName, LocalDate expectedDate) {}

    private record PurchaseOrderPage(List<PurchaseOrderItem> content) {}
}
