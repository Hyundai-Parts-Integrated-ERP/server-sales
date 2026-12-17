package com.allright.serversales.salesorder.dto;

public record SalesOrderKpiCount(
        long requestedCount,
        long approvedCount,
        long delayedCount,
        long receivedCount,
        long canceledCount,
        long rejectedCount
) {
}
