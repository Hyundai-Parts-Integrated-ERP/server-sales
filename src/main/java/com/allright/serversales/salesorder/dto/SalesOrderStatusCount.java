package com.allright.serversales.salesorder.dto;

import com.allright.serversales.salesorder.domain.SalesOrderStatus;

public record SalesOrderStatusCount(
        SalesOrderStatus status,
        long count
) {
}
