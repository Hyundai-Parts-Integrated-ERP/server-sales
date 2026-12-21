package com.allright.serversales.salesorder.dto.response;

import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "발주 요청 KPI")
public record SalesOrderKpiResponse(
        @Schema(description = "진행 중 건수. `REQUESTED`와 `APPROVED`의 합", example = "3")
        long activeCount,

        @Schema(description = "`REQUESTED` 건수", example = "1")
        long requestedCount,

        @Schema(description = "`APPROVED` 건수. 지점에서는 도착 대기 건수", example = "2")
        long approvedCount,

        @Schema(description = "지연 건수. 도착 희망일이 지난 `APPROVED`", example = "0")
        long delayedCount,

        @Schema(description = "`RECEIVED` 건수. 도착 입고까지 끝난 발주", example = "12")
        long receivedCount,

        @Schema(description = "`CANCELED` 건수", example = "1")
        long canceledCount,

        @Schema(description = "`REJECTED` 건수", example = "2")
        long rejectedCount
) {

    public static SalesOrderKpiResponse from(SalesOrderKpiCount count) {
        return new SalesOrderKpiResponse(
                count.requestedCount() + count.approvedCount(),
                count.requestedCount(),
                count.approvedCount(),
                count.delayedCount(),
                count.receivedCount(),
                count.canceledCount(),
                count.rejectedCount());
    }
}
