package com.allright.serversales.dashboard.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class DashboardAggregateCacheTest {

    @Test
    @DisplayName("공유한 조회의 응답을 완료하기 전에 성공 결과의 만료 기준을 확정한다")
    void recordsExpirationBeforeCompletingSharedResponse() {
        var time = new AtomicLong();
        var cache = new DashboardAggregateCache<String, Integer>(time::get);
        var load = new CompletableFuture<Integer>();
        var first = cache.get("key", () -> load);
        var concurrent = cache.get("key", () -> {
            throw new AssertionError("같은 키의 외부 조회가 중복으로 실행됨");
        });

        var atResponse = first.thenApply(value -> {
            time.addAndGet(Duration.ofSeconds(59).toNanos());
            assertThat(cache.get("key", () -> CompletableFuture.completedFuture(2)).join()).isEqualTo(1);
            time.addAndGet(Duration.ofSeconds(2).toNanos());
            return cache.get("key", () -> CompletableFuture.completedFuture(2)).join();
        });
        load.complete(1);

        assertThat(concurrent.join()).isEqualTo(1);
        assertThat(atResponse.join()).isEqualTo(2);
    }
}
