package com.allright.serversales.salesorder.dto;

import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;

import java.time.LocalDate;
import java.util.List;

// 권한 범위와 기본값을 적용한 실제 조회 조건
public record SalesOrderSearchCriteria(
        String keyword,
        List<SalesOrderStatus> statuses,
        String toWarehouseCode,
        String sku,
        SalesOrderPriority priority,
        Boolean delayed,
        LocalDate from,
        LocalDate to,
        LocalDate today
) {
}
