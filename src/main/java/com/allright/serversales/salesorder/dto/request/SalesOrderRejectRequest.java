package com.allright.serversales.salesorder.dto.request;

import com.allright.serversales.salesorder.domain.RejectReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "발주 요청 거절 요청")
public record SalesOrderRejectRequest(
        @Schema(description = "거절 사유 코드. `OUT_OF_STOCK`, `POLICY_VIOLATION`, `DUPLICATE_REQUEST`, `OTHER` 중 하나",
                example = "OUT_OF_STOCK", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull RejectReason reasonCode,

        @Schema(description = "거절 메모. `reasonCode`가 `OTHER`이면 필수이고 그 외에는 생략 가능함. 지점이 상세에서 확인함",
                example = "본사 재고 없음", maxLength = 200, nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @Size(max = 200) String memo
) {
}
