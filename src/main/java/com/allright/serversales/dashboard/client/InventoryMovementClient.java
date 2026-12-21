package com.allright.serversales.dashboard.client;

import com.allright.serversales.dashboard.dto.response.DashboardChartsResponse.DailyMovement;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class InventoryMovementClient {

    private final RestClient inventoryRestClient;

    public List<DailyMovement> getDailyMovements(LocalDate from, LocalDate to) {
        DailyMovementResponse response = inventoryRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/internal/stocks/movements/daily")
                        .queryParam("from", from)
                        .queryParam("to", to)
                        .build())
                .retrieve()
                .body(DailyMovementResponse.class);

        long expectedDays = ChronoUnit.DAYS.between(from, to) + 1;
        if (response == null || response.days() == null || response.days().size() != expectedDays) {
            throw new RestClientException("Inventory 일별 입출고 집계 범위가 요청과 일치하지 않음");
        }

        List<DailyMovement> movements = new ArrayList<>(response.days().size());
        for (int i = 0; i < response.days().size(); i++) {
            MovementDay day = response.days().get(i);
            if (day == null || !from.plusDays(i).equals(day.date())
                    || day.inbound() == null || day.outbound() == null
                    || day.inbound() < 0 || day.outbound() < 0) {
                throw new RestClientException("Inventory 일별 입출고 집계 응답이 유효하지 않음");
            }
            movements.add(new DailyMovement(day.date(), day.inbound(), day.outbound()));
        }
        return List.copyOf(movements);
    }

    private record DailyMovementResponse(List<MovementDay> days) {
    }

    private record MovementDay(LocalDate date, Long inbound, Long outbound) {
    }
}
