package com.allright.serversales.salesorder.dto;

import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;

import java.time.LocalDate;
import java.util.List;

// 요청으로 받은 조회 조건
public record SalesOrderSearchCondition(
        String keyword,
        List<SalesOrderStatus> statuses,
        String branchCode,
        String sku,
        SalesOrderPriority priority,
        Boolean delayed,
        LocalDate from,
        LocalDate to
) {
}
