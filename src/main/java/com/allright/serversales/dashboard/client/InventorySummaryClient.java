package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.response.DashboardSummaryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@RequiredArgsConstructor
public class InventorySummaryClient {

    private final RestClient inventoryRestClient;

    public DashboardSummaryResponse.Inventory getSummary() {
        // branchCode를 보내지 않으면 Inventory가 전체 창고를 집계해서 본사 대시보드에 맞음
        return inventoryRestClient.get()
                .uri("/internal/stocks/summary")
                .retrieve()
                .body(DashboardSummaryResponse.Inventory.class);
    }

    public DashboardSummaryResponse.Inventory getSummary(String branchCode) {
        // 지점 대시보드는 그 지점 창고의 재고만 보여야 해서 branchCode를 보냄
        return inventoryRestClient.get()
                .uri(uriBuilder -> uriBuilder.path("/internal/stocks/summary")
                        .queryParam("branchCode", branchCode)
                        .build())
                .retrieve()
                .body(DashboardSummaryResponse.Inventory.class);
    }
}
