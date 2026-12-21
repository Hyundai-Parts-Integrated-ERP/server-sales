package com.allright.serversales.salesorder.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

@Schema(description = "발주 요청 가용 재고 조회 결과. 조회 시점의 값이며 승인할 때 다시 검증됨")
public record SalesOrderAvailabilityResponse(
        @Schema(description = "조회한 창고 코드. 요청에서 지정하지 않았으면 SO의 출고 창고임", example = "WH-HQ-001")
        String warehouseCode,

        @Schema(description = "조회 시각. 이 시각의 재고 스냅샷임", example = "2026-12-08T09:00:00+09:00")
        OffsetDateTime asOf,

        @Schema(description = "라인별 재고. SO 라인 순서와 같음")
        List<Line> lines
) {

    @Schema(name = "SalesOrderAvailabilityLine", description = "SO 라인별 재고")
    public record Line(
            @Schema(description = "라인 번호. 1부터 시작", example = "1")
            int lineNo,

            @Schema(description = "품목 SKU", example = "OIL-FLT-001")
            String sku,

            @Schema(description = "SO가 요청한 수량", example = "50")
            int requestedQuantity,

            @Schema(description = "조회 창고의 현재고", example = "245")
            int currentQuantity,

            @Schema(description = "조회 창고의 예약 재고. 다른 SO에 배정되어 사용할 수 없는 수량임", example = "5")
            int reservedQuantity,

            @Schema(description = "가용 재고. 현재고에서 예약 재고를 뺀 값임", example = "240")
            int availableQuantity,

            @Schema(description = "같은 SKU의 가용 재고를 발주 줄 번호 순으로 적용한 뒤 해당 줄에서 충당하지 못한 요청 수량", example = "0")
            int shortageQuantity
    ) {}
}
