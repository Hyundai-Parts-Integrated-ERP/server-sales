package com.allright.serversales.salesorder.event;

import com.allright.serversales.salesorder.domain.DiscrepancyReason;

// 승인 수량과 다르게 받은 도착 확인 한 건. 커밋 뒤 본사 알림에 씀
public record SalesOrderReceivedWithDiscrepancyEvent(
        String soNumber,
        String receivedBy,
        DiscrepancyReason reason,
        String traceId
) {
}
