package com.allright.serversales.salesorder.client;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

@Component
public class StubWarehouseClient implements WarehouseClient {

    private static final Map<String, String> SUPPLY_WAREHOUSES = Map.of(
            "WH-BR-001", "WH-HQ-001",
            "WH-BR-002", "WH-HQ-002",
            "WH-BR-003", "WH-HQ-003"
    );

    @Override
    public Optional<String> findSupplyWarehouseCode(String branchCode) {
        return Optional.ofNullable(SUPPLY_WAREHOUSES.get(branchCode));
    }
}
