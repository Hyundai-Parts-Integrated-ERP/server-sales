package com.allright.serversales.global.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "공통 에러 응답")
public record ErrorResponse(
        @Schema(description = "에러 코드. 클라이언트 분기에 사용함", example = "VALIDATION_ERROR")
        String code,

        @Schema(description = "사용자에게 보여줄 수 있는 메시지임", example = "입력값을 확인해 주세요.")
        String message,

        @Schema(description = "요청 추적 ID. 문의할 때 함께 전달해야 함", example = "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47")
        String traceId,

        @Schema(description = "필드별 오류 목록. 필드 단위 오류가 있을 때만 포함됨")
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        List<FieldViolation> errors
) {

    @Schema(description = "필드 단위 오류")
    public record FieldViolation(
            @Schema(description = "오류가 난 요청 필드명임", example = "supplyWarehouseCode")
            String field,

            @Schema(description = "오류 사유임", example = "지점은 담당 창고가 필수입니다.")
            String reason
    ) {
    }
}
