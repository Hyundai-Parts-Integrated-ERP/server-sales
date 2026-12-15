package com.allright.serversales.dashboard.controller.docs;

import com.allright.serversales.dashboard.dto.DashboardSummaryResponse;
import com.allright.serversales.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;

@Tag(name = "Dashboard", description = "본사 대시보드 KPI 조회")
public interface DashboardControllerDocs {

    String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Operation(summary = "본사 대시보드 KPI",
            description = """
            본사 대시보드 상단 카드에 보여줄 재고, 구매, 발주 KPI 8종을 한 번에 조회함
            - 본사(`HQ`)만 조회 가능하고 지점(`BRANCH`)은 403 `FORBIDDEN`임
            - `inventory`는 Inventory의 전체 창고 기준 재고 KPI, `procurement`는 Procurement의 구매 KPI, `sales`는 Sales의 전체 지점 발주 KPI임
            - `procurement.inTransitCount`는 확정되고 아직 입고되지 않은 구매 주문 수, `delayedCount`는 그중 도착 예정일이 지난 수임
            - `sales.requestedCount`는 `REQUESTED` 발주 수, `approvedCount`는 `APPROVED` 발주 수이며 기간 제한 없이 집계함
            - Inventory나 Procurement 호출이 실패하면 해당 필드만 `null`이고 `unavailableServices`에 `inventory`, `procurement`를 넣어 200으로 응답함
            - 두 서비스가 모두 실패해도 `sales`는 Sales 자체 데이터라 200으로 응답함
            - Procurement가 역할 검사로 거부한 경우도 `procurement`는 `null`이고 `unavailableServices`에 들어감
            - `X-User-Role`은 Procurement 호출에 그대로 전달함
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = DashboardSummaryResponse.class),
                            examples = {
                                    @ExampleObject(name = "전체 성공", value = """
                                            {
                                                "inventory": {
                                                    "totalSku": 40,
                                                    "lowStockCount": 4,
                                                    "outOfStockCount": 3,
                                                    "adjustmentCountLast7Days": 2
                                                },
                                                "procurement": {
                                                    "inTransitCount": 2,
                                                    "delayedCount": 0
                                                },
                                                "sales": {
                                                    "requestedCount": 1,
                                                    "approvedCount": 1
                                                },
                                                "generatedAt": "2026-12-15T09:30:00+09:00",
                                                "unavailableServices": []
                                            }
                                            """),
                                    @ExampleObject(name = "Inventory 조회 실패", value = """
                                            {
                                                "inventory": null,
                                                "procurement": {
                                                    "inTransitCount": 2,
                                                    "delayedCount": 0
                                                },
                                                "sales": {
                                                    "requestedCount": 1,
                                                    "approvedCount": 1
                                                },
                                                "generatedAt": "2026-12-15T09:30:00+09:00",
                                                "unavailableServices": ["inventory"]
                                            }
                                            """)
                            })),

            @ApiResponse(
                    responseCode = "400",
                    description = "- `VALIDATION_ERROR`: `X-User-Role` 헤더가 없는 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "VALIDATION_ERROR", value = """
                                    {
                                        "code": "VALIDATION_ERROR",
                                        "message": "입력값을 확인해 주세요.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "401",
                    description = "- `UNAUTHENTICATED`: `X-Tenancy-Type` 또는 `X-Tenancy-Code` 헤더가 없거나 빈 값인 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "UNAUTHENTICATED", value = """
                                    {
                                        "code": "UNAUTHENTICATED",
                                        "message": "인증이 필요합니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "403",
                    description = "- `FORBIDDEN`: 소속이 본사(`HQ`)가 아닌 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "FORBIDDEN", value = """
                                    {
                                        "code": "FORBIDDEN",
                                        "message": "접근 권한이 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)))
    })
    DashboardSummaryResponse getSummary(
            @Parameter(description = "소속 유형. `HQ`만 조회 가능함. Gateway가 채움", example = "HQ")
            String tenancyType,

            @Parameter(description = "소속 코드. Gateway가 채움", example = "HQ")
            String tenancyCode,

            @Parameter(description = "사용자 역할. Procurement 호출에 그대로 전달함. Gateway가 채움", example = "HQ_MANAGER")
            String role);
}
