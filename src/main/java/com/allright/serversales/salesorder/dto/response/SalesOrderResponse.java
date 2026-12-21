package com.allright.serversales.salesorder.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

@Schema(description = "발주 요청(SO) 응답")
public record SalesOrderResponse(
        @Schema(description = "SO 번호. `SO-연도-4자리` 형식", example = "SO-2026-0012")
        String soNumber,

        @Schema(description = "SO 상태. 작성 직후는 `REQUESTED`이고 본사가 승인하면 `APPROVED`, 거절하면 `REJECTED`가 됨", example = "REQUESTED")
        String status,

        @Schema(description = "긴급도. `NORMAL` 또는 `URGENT`", example = "URGENT")
        String priority,

        @Schema(description = "요청자 사원번호. 작성 시 `X-Employee-Number` 헤더 값이며, 이 기능 추가 전에 만들어진 발주는 `UNKNOWN`임",
                example = "BR003")
        String requestedBy,

        @Schema(description = "도착 희망일. 이 기능 추가 전에 만들어진 발주는 요청일과 같은 값임", example = "2026-12-15")
        LocalDate desiredDate,

        @Schema(description = "출고 창고 코드. 요청 지점의 담당 창고", example = "WH-HQ-001")
        String fromWarehouseCode,

        @Schema(description = "도착 창고 코드. 요청 지점의 창고", example = "WH-BR-001")
        String toWarehouseCode,

        @Schema(description = "요청일", example = "2026-12-08")
        LocalDate requestedAt,

        @Schema(description = "승인자 사원번호. 승인 전에는 null임", example = "HQ002", nullable = true)
        String approvedBy,

        @Schema(description = "승인일. Asia/Seoul 날짜 기준이고 승인 전에는 null임", example = "2026-12-09", nullable = true)
        LocalDate approvedAt,

        @Schema(description = "총액. 라인별 단가 × 수량의 합", example = "535000")
        long totalAmount,

        @Schema(description = "요청 메모. 없으면 null", example = "정기 보충 발주", nullable = true)
        String note,

        @Schema(description = "거절 사유 코드. 거절되지 않았으면 null", example = "OUT_OF_STOCK", nullable = true)
        String rejectReasonCode,

        @Schema(description = "거절 메모. 없으면 null", example = "본사 재고 없음", nullable = true)
        String rejectMemo,

        @Schema(description = "거절자 사원번호. 거절 이력이 없으면 null임", example = "HQ002", nullable = true)
        String rejectedBy,

        @Schema(description = "거절일. Asia/Seoul 날짜 기준이며 거절 이력이 없으면 null임", example = "2026-12-09", nullable = true)
        LocalDate rejectedAt,

        @Schema(description = "취소 사유. 취소되지 않았거나 지점이 사유 없이 취소했으면 null", example = "중복 작성", nullable = true)
        String cancelReason,

        @Schema(description = "취소자 사원번호. 취소 이력이 없으면 null임", example = "BR003", nullable = true)
        String canceledBy,

        @Schema(description = "취소일. Asia/Seoul 날짜 기준이며 취소 이력이 없으면 null임", example = "2026-12-09", nullable = true)
        LocalDate canceledAt,

        @Schema(description = "도착 확인자 사원번호. 도착 확인 전이나 이 기능 추가 전 확인된 발주는 null임", example = "BR003", nullable = true)
        String receivedBy,

        @Schema(description = "도착일. Asia/Seoul 날짜 기준이고 도착 확인 전에는 null임", example = "2026-12-17", nullable = true)
        LocalDate receivedAt,

        @Schema(description = "수신 창고 코드. 도착 확인 전이나 이 기능 추가 전 확인된 발주는 null임", example = "WH-BR-001", nullable = true)
        String receivingWarehouseCode,

        @Schema(description = "수량 차이 사유. `MISSING`, `DAMAGED`, `OTHER`. 차이가 없으면 null임", example = "DAMAGED", nullable = true)
        String discrepancyReasonCode,

        @Schema(description = "입고 메모. 차이가 없거나 메모가 없으면 null임", example = "박스 1개 파손", nullable = true)
        String receiveMemo,

        @Schema(description = "SO 라인. 요청한 순서와 같음")
        List<Line> lines
) {

    @Schema(description = "SO 라인")
    public record Line(
        @Schema(description = "라인 번호. 1부터 시작", example = "1")
        int lineNo,

        @Schema(description = "품목 SKU", example = "OIL-FLT-001")
        String sku,

        @Schema(description = "품목명. 작성 시점 값을 저장한 것으로 이후 바뀌지 않음", example = "오일필터")
        String name,

        @Schema(description = "단위. 작성 시점 값이고 이 기능 추가 전에 만들어진 발주는 null임", example = "EA", nullable = true)
        String unit,

        @Schema(description = "단가. 작성 시점 값을 저장한 것으로 이후 바뀌지 않음", example = "3200")
        long unitPrice,

        @Schema(description = "요청 수량. 승인하면 그대로 승인 수량이 됨", example = "50")
        int quantity,

        @Schema(description = "도착 수량. 도착 확인 전에는 null임", example = "48", nullable = true)
        Integer receivedQuantity
    ) {}
}
