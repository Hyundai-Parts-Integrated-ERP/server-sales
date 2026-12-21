package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.response.DashboardTodosResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.util.List;

@Component
@RequiredArgsConstructor
public class ProcurementTodoClient {

    private final ProcurementSummaryClient procurementSummaryClient;

    public List<DashboardTodosResponse.DelayedTodo> findDelayedOrders() {
        var delayed = procurementSummaryClient.fetchDashboard().delayed();
        if (delayed == null) {
            throw new RestClientException("Procurement 내부 요약 응답에 지연 목록이 없음");
        }
        return delayed.stream()
                .map(order -> new DashboardTodosResponse.DelayedTodo(
                        DashboardTodosResponse.DelayedType.PURCHASE_ORDER,
                        order.poNo(), order.vendorName(), order.delayDays()))
                .toList();
    }
}
