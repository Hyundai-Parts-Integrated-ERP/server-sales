package com.allright.serversales.salesorder.client;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

@Component
public class StubWarehouseClient implements WarehouseClient {

    private static final Map<String, String> SUPPLY_WAREHOUSES = Map.of(
            "WH-BR-001", "WH-HQ_001",
            "WH-BR-002", "WH-HQ_002",
            "WH-BR-003", "WH-HQ_003"
    );

    @Override
    public Optional<String> findSupplyWarehouseCode(String branchCode) {
        return Optional.empty();
    }
}
