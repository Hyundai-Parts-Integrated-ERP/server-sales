package com.allright.serversales.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

@Schema(description = "지점 운영 요약")
public record BranchDashboardResponse(
        @Schema(description = "재고 부족 SKU 수. 자기 지점 창고의 현재 값이며 Inventory 조회에 실패하면 null임",
                example = "2", nullable = true)
        Long lowStockSkuCount,

        @Schema(description = "품절 SKU 수. 자기 지점 창고의 현재 값이며 Inventory 조회에 실패하면 null임",
                example = "1", nullable = true)
        Long outOfStockSkuCount,

        @Schema(description = "입고 대기 건수. 도착 확인 전인 `APPROVED` 발주 수이며 기간과 무관한 현재 값임", example = "1")
        long awaitingReceiptCount,

        @Schema(description = "기간 내 입고 건수. 기간 안에 도착 확인한 `RECEIVED` 발주 수", example = "7")
        long receivedOrderCount,

        @Schema(description = "기간 내 공급가액 합계(원). 입고한 발주의 품목 단가 스냅샷 × 수량의 합", example = "1240000")
        long receivedSupplyAmount,

        @Schema(description = "응답을 만든 시각. Asia/Seoul 오프셋을 포함함", example = "2026-12-16T10:30:00+09:00")
        OffsetDateTime asOf,

        @Schema(description = "조회에 실패한 서비스 이름(`inventory`). 모두 성공하면 빈 목록임", example = "[]")
        List<String> unavailableServices
) {
}
