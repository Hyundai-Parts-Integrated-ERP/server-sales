package com.allright.serversales.dashboard.client;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@RequiredArgsConstructor
public class WarehouseNameClient {

    private final RestClient inventoryRestClient;

    // 실패는 예외로 그대로 던짐. 대시보드는 Service에서 null과 unavailableServices로 바꿈
    public String getName(String warehouseCode) {
        WarehouseResponse response = inventoryRestClient.get()
                .uri("/internal/warehouses/{code}", warehouseCode)
                .retrieve()
                .body(WarehouseResponse.class);
        return response == null ? null : response.name();
    }

    private record WarehouseResponse(String name) {}
}