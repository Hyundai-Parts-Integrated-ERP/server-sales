package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.response.DashboardSummaryResponse;
import com.allright.serversales.global.auth.AuthHeaders;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Component
public class ProcurementSummaryClient {

    private final RestClient procurementRestClient;

    private final String internalToken;

    public ProcurementSummaryClient(
            @Qualifier("procurementRestClient") RestClient procurementRestClient,
            @Value("${internal.token}") String internalToken) {
        this.procurementRestClient = procurementRestClient;
        this.internalToken = internalToken;
    }

    public DashboardSummaryResponse.Procurement getSummary() {
        var result = fetchDashboard();
        return new DashboardSummaryResponse.Procurement(result.inProgressCount(), result.delayedCount());
    }

    ProcurementDashboard fetchDashboard() {
        var result = procurementRestClient.get()
                .uri("/internal/purchase-orders/summary")
                .header(AuthHeaders.INTERNAL_TOKEN, internalToken)
                .retrieve()
                .body(ProcurementDashboard.class);
        if (result == null) {
            throw new RestClientException("Procurement 내부 요약 응답 본문이 비어 있음");
        }
        return result;
    }

    record ProcurementDashboard(
            long inProgressCount,
            long arrivingWithin7DaysCount,
            long delayedCount,
            long draftCount,
            Map<String, Long> statusCounts,
            List<DelayedPurchaseOrder> delayed) {
    }

    record DelayedPurchaseOrder(String poNo, String vendorName, LocalDate expectedDate, long delayDays) {
    }
}
