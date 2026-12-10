package com.allright.serversales.salesorder.dto;

public record SalesOrderKpiCount(
        long requestedCount,
        long approvedCount,
        long delayedCount
) {
}
