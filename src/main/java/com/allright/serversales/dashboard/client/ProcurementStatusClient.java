package com.allright.serversales.dashboard.client;

import com.allright.serversales.global.auth.AuthHeaders;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;

@Component
@RequiredArgsConstructor
public class ProcurementStatusClient {

    private final RestClient procurementRestClient;

    public long count(String role, String status, LocalDate from, LocalDate to) {
        PurchaseOrderPage page = procurementRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/procurement/purchase-orders")
                        .queryParam("statuses", status)
                        // 작성일 기준 기간임. Procurement는 양 끝 날짜를 포함하고 최대 365일까지 허용함
                        .queryParam("from", from)
                        .queryParam("to", to)
                        // 목록은 필요 없고 전체 건수만 필요해서 1건만 받음
                        .queryParam("size", 1)
                        .build())
                // Procurement가 이 헤더로 본사 권한을 다시 검사함
                .header(AuthHeaders.ROLE, role)
                .retrieve()
                .body(PurchaseOrderPage.class);
        // 본문이 비면 0건과 구분되지 않으므로 실패로 던져 호출 측이 null 처리하게 함
        if (page == null) {
            throw new RestClientException("Procurement 구매 주문 응답 본문이 비어 있음");
        }
        return page.totalElements();
    }

    private record PurchaseOrderPage(long totalElements) {}
}