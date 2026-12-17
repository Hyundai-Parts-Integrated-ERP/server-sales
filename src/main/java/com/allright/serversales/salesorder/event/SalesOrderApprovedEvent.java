package com.allright.serversales.salesorder.event;

// 발주 승인 한 건. 커밋 뒤 출고 알림에 씀
public record SalesOrderApprovedEvent(
        String soNumber,
        String toWarehouseCode,
        String approvedBy,
        String traceId
) {
}
