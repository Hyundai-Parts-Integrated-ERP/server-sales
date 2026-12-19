package com.allright.serversales.dashboard.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

final class DashboardAggregateCache<K, V> {

    private final Cache<K, V> completed;
    private final Map<K, CompletableFuture<V>> inFlight = new HashMap<>();

    DashboardAggregateCache(Ticker ticker) {
        completed = Caffeine.newBuilder()
                .maximumSize(128)
                .expireAfterWrite(Duration.ofMinutes(1))
                .ticker(ticker)
                .build();
    }

    CompletableFuture<V> get(K key, Supplier<CompletableFuture<V>> load) {
        CompletableFuture<V> result;
        synchronized (inFlight) {
            V cached = completed.getIfPresent(key);
            if (cached != null) {
                return CompletableFuture.completedFuture(cached);
            }
            var pending = inFlight.get(key);
            if (pending != null) {
                return pending;
            }
            result = new CompletableFuture<>();
            inFlight.put(key, result);
        }

        // 외부 조회는 다른 키의 캐시 조회를 막지 않도록 잠금 밖에서 시작함
        try {
            load.get().whenComplete((value, failure) -> finish(key, result, value, failure));
        } catch (RuntimeException e) {
            finish(key, result, null, e);
        }
        return result;
    }

    private void finish(K key, CompletableFuture<V> result, V value, Throwable failure) {
        synchronized (inFlight) {
            if (failure == null && value != null) {
                completed.put(key, value);
            }
            inFlight.remove(key);
        }
        // 응답을 완료하기 전에 캐시의 만료 기준이 기록되어 있어야 함
        if (failure == null) {
            result.complete(value);
        } else {
            result.completeExceptionally(failure);
        }
    }
}
