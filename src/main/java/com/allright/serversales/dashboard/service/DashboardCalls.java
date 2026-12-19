package com.allright.serversales.dashboard.service;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@Component
public class DashboardCalls {

    private static final int MAX_CONCURRENT_CHART_CALLS = 8;
    private static final Duration CHART_TIMEOUT = Duration.ofSeconds(10);

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore chartPermits = new Semaphore(MAX_CONCURRENT_CHART_CALLS, true);

    public <T> CompletableFuture<T> submit(Supplier<T> call) {
        return CompletableFuture.supplyAsync(call, executor);
    }

    public <T> T await(Future<T> result) {
        try {
            return result.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResourceAccessException("대시보드 외부 조회가 중단되었습니다.");
        } catch (ExecutionException e) {
            throw callFailure(e);
        }
    }

    public <T> List<T> queryChart(List<Supplier<T>> queries) {
        long deadline = System.nanoTime() + CHART_TIMEOUT.toNanos();
        List<Future<T>> pending = new ArrayList<>(queries.size());
        try {
            for (Supplier<T> query : queries) {
                pending.add(executor.submit(() -> {
                    chartPermits.acquire();
                    try {
                        return query.get();
                    } finally {
                        chartPermits.release();
                    }
                }));
            }
            List<T> results = new ArrayList<>(queries.size());
            for (Future<T> future : pending) {
                results.add(future.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS));
            }
            return results;
        } catch (TimeoutException e) {
            throw new ResourceAccessException("대시보드 차트 외부 조회 시간이 초과되었습니다.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResourceAccessException("대시보드 차트 외부 조회가 중단되었습니다.");
        } catch (ExecutionException e) {
            throw callFailure(e);
        } finally {
            pending.forEach(future -> {
                if (!future.isDone()) {
                    future.cancel(true);
                }
            });
        }
    }

    private RuntimeException callFailure(ExecutionException exception) {
        Throwable cause = exception.getCause();
        if (cause instanceof RuntimeException runtimeException) {
            return runtimeException;
        }
        if (cause instanceof Error error) {
            throw error;
        }
        return new IllegalStateException("대시보드 외부 조회 실패", cause);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
