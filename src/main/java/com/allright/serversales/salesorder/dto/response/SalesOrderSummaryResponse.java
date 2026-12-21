package com.allright.serversales.salesorder.dto.response;

import com.allright.serversales.salesorder.domain.SalesOrder;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

@Schema(description = "발주 요청 목록의 항목")
public record SalesOrderSummaryResponse(
        @Schema(description = "SO 번호", example = "SO-2026-0012")
        String soNumber,

        @Schema(description = "첫 번째 라인의 품목명", example = "오일필터")
        String name,

        @Schema(description = "도착 창고(요청 지점) 코드", example = "WH-BR-001")
        String toWarehouseCode,

        @Schema(description = "요청자 사원번호", example = "BR003")
        String requestedBy,

        @Schema(description = "상태(REQUESTED, APPROVED, REJECTED, RECEIVED, CANCELED)", example = "REQUESTED")
        String status,

        @Schema(description = "긴급도(NORMAL, URGENT)", example = "NORMAL")
        String priority,

        @Schema(description = "요청일", example = "2026-12-08")
        LocalDate requestedAt,

        @Schema(description = "도착 희망일", example = "2026-12-15")
        LocalDate desiredDate,

        @Schema(description = "지연 여부. 도착 희망일이 지난 APPROVED이면 true임", example = "false")
        boolean delayed,

        @Schema(description = "라인 수", example = "2")
        int lineCount,

        @Schema(description = "전체 라인의 수량 합", example = "5")
        long totalQuantity,

        @Schema(description = "총액. 라인별 단가 × 수량의 합", example = "535000")
        long totalAmount,

        @Schema(description = "승인일. 승인 전에는 null임", example = "2026-12-09", nullable = true)
        LocalDate approvedAt,

        @Schema(description = "입고일. 도착 확인 전에는 null임", example = "2026-12-12", nullable = true)
        LocalDate receivedAt
) {

    public static SalesOrderSummaryResponse from(SalesOrder order, LocalDate today) {
        return new SalesOrderSummaryResponse(
                order.getSoNumber(),
                order.getFirstItemName(),
                order.getToWarehouseCode(),
                order.getRequestedBy(),
                order.getStatus().name(),
                order.getPriority().name(),
                order.getRequestedAt(),
                order.getDesiredDate(),
                order.isDelayed(today),
                order.getLineCount(),
                order.getTotalQuantity(),
                order.getTotalAmount(),
                order.getApprovedAt(),
                order.getReceivedAt());
    }
}
