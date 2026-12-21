package com.allright.serversales.dashboard.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

@Schema(description = "본사 대시보드 할 일 목록")
public record DashboardTodosResponse(
        @Schema(description = "승인 대기 탭. `REQUESTED` 발주를 요청일 최신순으로 최대 7건 담음. `type`으로 다른 탭만 요청하면 null임",
                nullable = true)
        List<SalesOrderTodo> approvalPending,

        @Schema(description = "입고 대기 탭. `APPROVED` 발주를 승인일 최신순으로 최대 7건 담음. `type`으로 다른 탭만 요청하면 null임",
                nullable = true)
        List<SalesOrderTodo> receiptPending,

        @Schema(description = "지연 탭. 도착 희망일이 지난 `APPROVED` 발주와 도착 예정일이 지난 `CONFIRMED` 구매 주문을 합쳐 지연 일수가 큰 순서로 최대 7건 담음. `type`으로 다른 탭만 요청하면 null임",
                nullable = true)
        List<DelayedTodo> delayed,

        @Schema(description = "조회에 실패한 서비스 이름(`inventory`, `procurement`). 모두 성공하면 빈 목록임", example = "[]")
        List<String> unavailableServices
) {

    @Schema(description = "발주 할 일 항목")
    public record SalesOrderTodo(
            @Schema(description = "SO 번호", example = "SO-2026-0012")
            String soNumber,

            @Schema(description = "도착 창고(요청 지점) 코드", example = "WH-BR-001")
            String toWarehouseCode,

            @Schema(description = "지점 이름. Inventory 조회에 실패하면 null임", example = "강남점", nullable = true)
            String branchName,

            @Schema(description = "품목 요약. 첫 품목 이름에 나머지 건수를 붙임", example = "오일 필터 외 1건")
            String summary,

            @Schema(description = "기준일. 승인 대기는 요청일, 입고 대기는 승인일임", example = "2026-12-08")
            LocalDate date
    ) {
    }

    @Schema(description = "지연 항목 종류(SALES_ORDER, PURCHASE_ORDER)")
    public enum DelayedType {
        SALES_ORDER,
        PURCHASE_ORDER
    }

    // 발주와 구매 주문을 한 목록에 섞어 보여줘서 번호와 상대방 이름을 공통 이름으로 씀
    @Schema(description = "지연 할 일 항목")
    public record DelayedTodo(
            @Schema(description = "종류. 발주는 `SALES_ORDER`, 구매 주문은 `PURCHASE_ORDER`임", example = "SALES_ORDER")
            DelayedType type,

            @Schema(description = "번호. 발주는 SO 번호, 구매 주문은 PO 번호임", example = "SO-2026-0009")
            String no,

            @Schema(description = "상대방 이름. 발주는 지점 이름(Inventory 조회에 실패하면 null), 구매 주문은 공급사 이름임",
                    example = "강남점", nullable = true)
            String counterpart,

            @Schema(description = "지연 일수. 발주는 도착 희망일, 구매 주문은 도착 예정일부터 오늘까지 일수임", example = "3")
            long delayDays
    ) {
    }
}
