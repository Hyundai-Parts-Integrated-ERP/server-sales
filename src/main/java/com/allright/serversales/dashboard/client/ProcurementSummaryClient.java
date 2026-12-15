package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.DashboardSummaryResponse;
import com.allright.serversales.global.auth.AuthHeaders;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@RequiredArgsConstructor
public class ProcurementSummaryClient {

    private final RestClient procurementRestClient;

    public DashboardSummaryResponse.Procurement getSummary(String role) {
        // Procurement에 내부 전용 API가 없어 외부 API를 호출함. 본사 역할인지는 그쪽에서 역할 헤더로 검사함
        return procurementRestClient.get()
                .uri("/api/v1/procurement/purchase-orders/summary")
                .header(AuthHeaders.ROLE, role)
                .retrieve()
                .body(DashboardSummaryResponse.Procurement.class);
    }
}
