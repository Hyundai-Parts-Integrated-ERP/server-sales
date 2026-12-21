package com.allright.serversales.dashboard.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

@Schema(description = "본사 대시보드 KPI")
public record DashboardSummaryResponse(
        @Schema(description = "재고 KPI. Inventory 조회에 실패하면 null임", nullable = true)
        Inventory inventory,

        @Schema(description = "구매 KPI. Procurement 조회에 실패하면 null임", nullable = true)
        Procurement procurement,

        @Schema(description = "발주 KPI. Sales 자체 데이터라 항상 값이 있음")
        Sales sales,

        @Schema(description = "응답을 만든 시각. Asia/Seoul 오프셋을 포함함", example = "2026-12-15T09:30:00+09:00")
        OffsetDateTime generatedAt,

        @Schema(description = "조회에 실패한 서비스 이름(`inventory`, `procurement`). 모두 성공하면 빈 목록임", example = "[]")
        List<String> unavailableServices
) {

    public record Inventory(
            @Schema(description = "재고 행이 있는 고유 SKU 수", example = "40")
            long totalSku,

            @Schema(description = "재고 부족(LOW) 행이 하나라도 있는 고유 SKU 수", example = "4")
            long lowStockCount,

            @Schema(description = "재고 없음(OUT) 행이 하나라도 있는 고유 SKU 수", example = "3")
            long outOfStockCount,

            @Schema(description = "최근 7일 재고 조정 건수", example = "2")
            long adjustmentCountLast7Days
    ) {
    }

    public record Procurement(
            @Schema(description = "도착 예정 건수. 확정됐고 아직 입고되지 않은 구매 주문 수", example = "2")
            long inTransitCount,

            @Schema(description = "지연 건수. 도착 예정 건수 중 도착 예정일이 지난 구매 주문 수", example = "0")
            long delayedCount
    ) {
    }

    public record Sales(
            @Schema(description = "`REQUESTED` 발주 건수", example = "1")
            long requestedCount,

            @Schema(description = "`APPROVED` 발주 건수", example = "1")
            long approvedCount
    ) {
    }
}