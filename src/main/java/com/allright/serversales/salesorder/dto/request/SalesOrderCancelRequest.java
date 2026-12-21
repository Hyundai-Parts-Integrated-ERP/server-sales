package com.allright.serversales.salesorder.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "발주 요청 취소 요청")
public record SalesOrderCancelRequest(
        @Schema(description = "취소 사유. 본사가 취소할 때는 필수이고 빈 값이면 400 `VALIDATION_ERROR`임. 지점은 생략 가능함. 지점이 상세에서 확인함",
                example = "중복 작성", maxLength = 500, nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @Size(max = 500) String reason
) {
}
