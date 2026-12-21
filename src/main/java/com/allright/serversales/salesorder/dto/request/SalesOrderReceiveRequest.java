package com.allright.serversales.salesorder.dto.request;

import com.allright.serversales.salesorder.domain.DiscrepancyReason;
import com.fasterxml.jackson.annotation.JsonAlias;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

@Schema(description = "발주 도착 입고 확인 요청. 본문을 생략하면 승인 수량 전량을 오늘 도착 창고로 받은 것으로 처리함")
public record SalesOrderReceiveRequest(
        @Schema(description = "수신 창고 코드. 자기 지점 창고만 가능하고 생략하면 발주의 도착 창고",
                example = "WH-BR-001", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @Size(max = 30) String receivingWarehouseCode,

        @Schema(description = "도착일. 승인일부터 오늘까지 가능하고 생략하면 오늘(Asia/Seoul)",
                example = "2026-12-17", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        LocalDate receivedDate,

        @Schema(description = "수량 차이 사유. `MISSING`(누락), `DAMAGED`(파손), `OTHER`(기타). "
                + "승인 수량과 다른 라인이 있으면 필수. `discrepancyReason`으로 보내도 됨",
                example = "DAMAGED", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @JsonAlias("discrepancyReason")
        DiscrepancyReason discrepancyReasonCode,

        @Schema(description = "입고 메모. 차이 사유가 `OTHER`이면 필수",
                example = "박스 1개 파손", maxLength = 200, nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @Size(max = 200) String memo,

        @Schema(description = "라인별 도착 수량. 승인된 모든 라인을 한 번씩 보내야 함",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty List<@Valid Line> lines
) {

    @Schema(description = "라인별 도착 수량")
    public record Line(
            @Schema(description = "라인 번호", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @Min(1) Integer lineNo,

            @Schema(description = "도착 수량. 0부터 승인 수량까지", example = "18",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @Min(0) Integer receivedQuantity
    ) {
    }
}
