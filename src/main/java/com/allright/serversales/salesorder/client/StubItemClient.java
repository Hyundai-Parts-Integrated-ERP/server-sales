package com.allright.serversales.salesorder.client;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

@Component
public class StubItemClient implements ItemClient{

    private static final Map<String, ItemInfo> ITEMS = Map.of(
            "OIL-FLT-001", new ItemInfo("OIL-FLT-001", "오일필터", 3200L),
            "AIR-FLT-002", new ItemInfo("AIR-FLT-002", "에어필터", 4500L),
            "WPR-BLD-24", new ItemInfo("WPR-BLD-24", "와이퍼 블레이드 24인치", 12000)
    );

    @Override
    public Optional<ItemInfo> findBySku(String sku) {
        return Optional.ofNullable(ITEMS.get(sku));
    }
}
