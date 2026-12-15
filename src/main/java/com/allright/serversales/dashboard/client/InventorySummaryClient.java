package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.DashboardSummaryResponse;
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
}
