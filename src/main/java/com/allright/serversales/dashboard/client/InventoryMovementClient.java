package com.allright.serversales.dashboard.client;

import com.allright.serversales.global.auth.AuthHeaders;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;

@Component
@RequiredArgsConstructor
public class InventoryMovementClient {

    private final RestClient inventoryRestClient;

    public long countInbound(LocalDate date) {
        return count(date, "INBOUND");
    }

    public long countOutbound(LocalDate date) {
        return count(date, "OUTBOUND");
    }

    private long count(LocalDate date, String type) {
        MovementPage page = inventoryRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/inventory/stock-movements")
                        .queryParam("types", type)
                        // 하루만 보려고 시작일과 종료일을 같게 보냄. Inventory는 양 끝 날짜를 포함함
                        .queryParam("from", date)
                        .queryParam("to", date)
                        // 목록은 필요 없고 전체 건수만 필요해서 1건만 받음
                        .queryParam("size", 1)
                        .build())
                // 대시보드는 본사 화면이라 전체 창고가 보이는 본사 소속으로 호출함
                .header(AuthHeaders.TENANCY_TYPE, "HQ")
                .header(AuthHeaders.TENANCY_CODE, "HQ")
                .retrieve()
                .body(MovementPage.class);
        // 본문이 비면 0건과 구분되지 않으므로 실패로 던져 호출 측이 null 처리하게 함
        if (page == null) {
            throw new RestClientException("Inventory 입출고 응답 본문이 비어 있음");
        }
        return page.totalElements();
    }

    private record MovementPage(long totalElements) {}
}
