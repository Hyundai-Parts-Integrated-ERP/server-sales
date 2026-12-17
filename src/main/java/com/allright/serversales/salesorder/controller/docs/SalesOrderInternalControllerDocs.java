package com.allright.serversales.salesorder.controller.docs;

import com.allright.serversales.global.exception.ErrorResponse;
import com.allright.serversales.salesorder.dto.SalesOrderKpiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.MediaType;

@Tag(name = "SalesOrderInternal", description = "서비스 간 발주 요청(SO) 조회. Gateway에 노출하지 않음")
public interface SalesOrderInternalControllerDocs {

    String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Operation(summary = "지점 발주 KPI",
            description = """
            지점 창고로 오는 발주 요청(SO) 건수를 조회함
            - Inventory가 모바일 요약의 도착 대기 건수(`approvedCount`)에 사용함
            - 소속 헤더 없이 `branchCode`의 지점 창고만 집계함
            - `activeCount`는 `REQUESTED`와 `APPROVED` 건수의 합임
            - `delayedCount`는 도착 희망일이 지난 `APPROVED` 건수이고 Asia/Seoul 날짜 기준임
            - `receivedCount`, `canceledCount`, `rejectedCount`는 각각 `RECEIVED`, `CANCELED`, `REJECTED` 건수임
            - 요청일 기간 제한 없이 집계함
            - 없는 지점 코드는 모든 건수가 0임
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = SalesOrderKpiResponse.class))),

            @ApiResponse(
                    responseCode = "400",
                    description = "- `VALIDATION_ERROR`: `branchCode`가 없거나 빈 값인 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "VALIDATION_ERROR", value = """
                                    {
                                        "code": "VALIDATION_ERROR",
                                        "message": "입력값을 확인해 주세요.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                        "errors": [
                                            { "field": "branchCode", "reason": "필수 입력값입니다." }
                                        ]
                                    }
                                    """)))
    })
    // 빈 값이 그대로 내려가면 해당 지점이 없어 0건으로 보이므로 입력 오류로 알림
    SalesOrderKpiResponse getBranchKpi(
            @Parameter(description = "지점 창고 코드", example = "WH-BR-001")
            @NotBlank String branchCode);
}
