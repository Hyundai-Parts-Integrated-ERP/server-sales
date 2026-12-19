package com.allright.serversales.dashboard.service;

import com.allright.serversales.dashboard.client.InventoryMovementClient;
import com.allright.serversales.dashboard.client.InventorySummaryClient;
import com.allright.serversales.dashboard.client.ProcurementStatusClient;
import com.allright.serversales.dashboard.client.ProcurementSummaryClient;
import com.allright.serversales.dashboard.dto.DashboardChartsResponse;
import com.allright.serversales.dashboard.dto.DashboardSummaryResponse;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

@Slf4j
@Component
public class DashboardExternalAggregates {

    private static final List<String> PURCHASE_ORDER_STATUSES =
            List.of("DRAFT", "CONFIRMED", "RECEIVED", "CANCELED");

    private final DashboardCalls calls;
    private final InventorySummaryClient inventorySummaryClient;
    private final ProcurementSummaryClient procurementSummaryClient;
    private final InventoryMovementClient inventoryMovementClient;
    private final ProcurementStatusClient procurementStatusClient;

    private final AsyncCache<Boolean, DashboardSummaryResponse.Inventory> inventorySummary;
    private final AsyncCache<String, DashboardSummaryResponse.Procurement> procurementSummary;
    private final AsyncCache<Period, List<DashboardChartsResponse.DailyMovement>> inventoryChart;
    private final AsyncCache<ProcurementPeriod, Map<String, Long>> procurementChart;

    @Autowired
    public DashboardExternalAggregates(DashboardCalls calls, InventorySummaryClient inventorySummaryClient,
                                       ProcurementSummaryClient procurementSummaryClient,
                                       InventoryMovementClient inventoryMovementClient,
                                       ProcurementStatusClient procurementStatusClient) {
        this(calls, inventorySummaryClient, procurementSummaryClient,
                inventoryMovementClient, procurementStatusClient, Ticker.systemTicker());
    }

    DashboardExternalAggregates(DashboardCalls calls, InventorySummaryClient inventorySummaryClient,
                                ProcurementSummaryClient procurementSummaryClient, InventoryMovementClient inventoryMovementClient,
                                ProcurementStatusClient procurementStatusClient, Ticker ticker) {
        this.calls = calls;
        this.inventorySummaryClient = inventorySummaryClient;
        this.procurementSummaryClient = procurementSummaryClient;
        this.inventoryMovementClient = inventoryMovementClient;
        this.procurementStatusClient = procurementStatusClient;
        this.inventorySummary = cache(ticker);
        this.procurementSummary = cache(ticker);
        this.inventoryChart = cache(ticker);
        this.procurementChart = cache(ticker);
    }

    public CompletableFuture<DashboardSummaryResponse.Inventory> inventorySummary() {
        return cached(inventorySummary, true, "inventory", inventorySummaryClient::getSummary);
    }

    public CompletableFuture<DashboardSummaryResponse.Procurement> procurementSummary(String role) {
        return cached(procurementSummary, role, "procurement", () -> procurementSummaryClient.getSummary(role));
    }

    public CompletableFuture<List<DashboardChartsResponse.DailyMovement>> inventoryChart(LocalDate from, LocalDate to) {
        var period = new Period(from, to);
        return cached(inventoryChart, period, "inventory", () -> queryMovements(period));
    }

    public CompletableFuture<Map<String, Long>> procurementChart(String role, LocalDate from, LocalDate to) {
        var key = new ProcurementPeriod(role, new Period(from, to));
        return cached(procurementChart, key, "procurement", () -> queryPurchaseOrderCounts(key));
    }

    private List<DashboardChartsResponse.DailyMovement> queryMovements(Period period) {
        List<LocalDate> dates = period.from().datesUntil(period.to().plusDays(1)).toList();
        List<Supplier<Long>> queries = new ArrayList<>(dates.size() * 2);
        for (LocalDate date : dates) {
            queries.add(() -> inventoryMovementClient.countInbound(date));
            queries.add(() -> inventoryMovementClient.countOutbound(date));
        }

        List<Long> counts = calls.queryChart(queries);
        List<DashboardChartsResponse.DailyMovement> result = new ArrayList<>(dates.size());
        for (int i = 0; i < dates.size(); i++) {
            result.add(new DashboardChartsResponse.DailyMovement(dates.get(i), counts.get(i * 2), counts.get(i * 2 + 1)));
        }
        return List.copyOf(result);
    }

    private Map<String, Long> queryPurchaseOrderCounts(ProcurementPeriod key) {
        List<Supplier<Long>> queries = PURCHASE_ORDER_STATUSES.stream()
                .<Supplier<Long>>map(status -> () -> procurementStatusClient.count(
                        key.role(), status, key.period().from(), key.period().to()))
                .toList();
        List<Long> counts = calls.queryChart(queries);

        Map<String, Long> result = new LinkedHashMap<>();
        for (int i = 0; i < PURCHASE_ORDER_STATUSES.size(); i++) {
            result.put(PURCHASE_ORDER_STATUSES.get(i), counts.get(i));
        }
        return Collections.unmodifiableMap(result);
    }

    private <K, V> CompletableFuture<V> cached(AsyncCache<K, V> cache, K key, String service, Supplier<V> query) {
        var result = cache.get(key, (ignored, executor) -> calls.submit(() -> {
            try {
                return query.get();
            } catch (RestClientException e) {
                log.warn("대시보드 {} 집계 조회 실패", service, e);
                return null;
            }
        }));
        return result.whenComplete((value, failure) -> {
            // 실패를 응답한 직후 들어오는 재시도도 바로 외부 서비스를 조회할 수 있어야 함
            if (value == null) {
                cache.asMap().remove(key, result);
            }
        });
    }

    private static <K, V> AsyncCache<K, V> cache(Ticker ticker) {
        return Caffeine.newBuilder()
                .maximumSize(128)
                .expireAfterWrite(Duration.ofMinutes(1))
                .ticker(ticker)
                .buildAsync();
    }

    private record Period(LocalDate from, LocalDate to) {
    }

    private record ProcurementPeriod(String role, Period period) {
    }
}
