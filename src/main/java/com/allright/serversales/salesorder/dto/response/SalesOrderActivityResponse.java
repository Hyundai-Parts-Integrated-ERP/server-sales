package com.allright.serversales.salesorder.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

@Schema(description = "지점 발주 처리 활동")
public record SalesOrderActivityResponse(
        @Schema(description = "주문 종류", example = "SO", allowableValues = {"SO"})
        String orderType,
        @Schema(description = "지점 발주 번호", example = "SO-2026-0001")
        String orderNumber,
        @Schema(description = "완료된 처리 동작", example = "APPROVED",
                allowableValues = {"REQUESTED", "APPROVED", "REJECTED", "CANCELED", "RECEIVED"})
        String action,
        @Schema(description = "오프셋을 포함한 실제 처리 시각", example = "2026-12-21T15:30:00+09:00")
        OffsetDateTime occurredAt
) {
}
