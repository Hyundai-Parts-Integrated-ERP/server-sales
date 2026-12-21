package com.allright.serversales.dashboard.dto.response;

import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Schema(description = "본사 대시보드 차트")
public record DashboardChartsResponse(
        @Schema(description = "일별 입출고 건수. 오늘 포함 `days`일을 오래된 날부터 하루에 한 항목씩 담음. Inventory 조회에 실패하면 null임",
                nullable = true)
        List<DailyMovement> dailyMovements,

        @Schema(description = "발주 상태별 건수. 요청일이 기간 안인 발주를 센 값이며 건수가 없는 상태도 0으로 담음",
                example = "{\"REQUESTED\": 3, \"APPROVED\": 2, \"REJECTED\": 0, \"RECEIVED\": 5, \"CANCELED\": 1}")
        Map<SalesOrderStatus, Long> salesOrderStatus,

        // 구매 주문 상태는 Procurement 소유라 이쪽 enum을 만들지 않고 이름 그대로 받음
        @Schema(description = "구매 주문 상태별 건수. 작성일이 기간 안인 구매 주문을 센 값이며 `DRAFT`, `CONFIRMED`, `RECEIVED`, `CANCELED` 순서로 담음. Procurement 조회에 실패하면 null임",
                example = "{\"DRAFT\": 1, \"CONFIRMED\": 4, \"RECEIVED\": 6, \"CANCELED\": 0}",
                nullable = true)
        Map<String, Long> purchaseOrderStatus,

        @Schema(description = "조회에 실패한 서비스 이름(`inventory`, `procurement`). 모두 성공하면 빈 목록임", example = "[]")
        List<String> unavailableServices
) {

    @Schema(description = "하루치 입출고 건수")
    public record DailyMovement(
            @Schema(description = "날짜", example = "2026-12-08")
            LocalDate date,

            @Schema(description = "입고(`INBOUND`) 이력 건수. 모든 창고의 합이며 재고 조정, 이동은 포함하지 않음", example = "12")
            long inbound,

            @Schema(description = "출고(`OUTBOUND`) 이력 건수. 모든 창고의 합이며 재고 조정, 이동은 포함하지 않음", example = "7")
            long outbound
    ) {
    }
}
