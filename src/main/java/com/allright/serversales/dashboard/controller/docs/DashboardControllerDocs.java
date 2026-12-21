package com.allright.serversales.dashboard.controller.docs;

import com.allright.serversales.dashboard.dto.response.BranchDashboardResponse;
import com.allright.serversales.dashboard.dto.response.DashboardChartsResponse;
import com.allright.serversales.dashboard.dto.response.DashboardSummaryResponse;
import com.allright.serversales.dashboard.dto.DashboardTodoType;
import com.allright.serversales.dashboard.dto.response.DashboardTodosResponse;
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

import java.time.LocalDate;

@Tag(name = "Dashboard", description = "본사 대시보드 KPI · 할 일 목록 · 차트, 지점 운영 요약 조회")
public interface DashboardControllerDocs {

    String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Operation(summary = "본사 대시보드 KPI",
            description = """
            본사 대시보드 상단 카드에 보여줄 재고, 구매, 발주 KPI 8종을 한 번에 조회함
            - 본사(`HQ`)만 조회 가능하고 지점(`BRANCH`)은 403 `FORBIDDEN`임
            - `inventory`는 Inventory의 전체 창고 기준 재고 KPI, `procurement`는 Procurement의 구매 KPI, `sales`는 Sales의 전체 지점 발주 KPI임
            - `procurement.inTransitCount`는 확정되고 아직 입고되지 않은 구매 주문 수, `delayedCount`는 그중 도착 예정일이 지난 수임
            - Inventory와 Procurement는 동시에 조회하고 성공한 외부 집계만 최대 1분 재사용함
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

    @Operation(summary = "본사 대시보드 할 일 목록",
            description = """
            본사 대시보드 하단의 할 일 3탭(승인 대기, 입고 대기, 지연)을 조회함
            - 본사(`HQ`)만 조회 가능하고 지점(`BRANCH`)은 403 `FORBIDDEN`임
            - `approvalPending`은 `REQUESTED` 발주를 요청일 최신순으로, `receiptPending`은 `APPROVED` 발주를 승인일 최신순으로 각각 최대 7건 담음
            - `delayed`는 도착 희망일이 오늘보다 이전인 `APPROVED` 발주와 도착 예정일이 오늘보다 이전인 `CONFIRMED` 구매 주문을 합쳐 지연 일수가 큰 순서로 최대 7건 담음
            - 구매 주문은 작성일 기준 오늘 포함 365일 안의 건만 확인함
            - `type`을 생략하면 3탭을 모두 담고, 보내면 그 탭만 계산하며 나머지 탭은 `null`임
            - `branchName`과 발주 지연의 `counterpart`는 Inventory 창고 조회로 채우며 실패하면 `null`임
            - Inventory나 Procurement 호출이 실패해도 200으로 응답하고, 실패한 서비스 이름을 `unavailableServices`에 넣음. Procurement가 실패하면 지연 탭에는 발주만 담김
            - `X-User-Role`은 Procurement 호출에 그대로 전달함
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = DashboardTodosResponse.class),
                            examples = {
                                    @ExampleObject(name = "3탭 전체", value = """
                                            {
                                                "approvalPending": [
                                                    {
                                                        "soNumber": "SO-2026-0012",
                                                        "toWarehouseCode": "WH-BR-001",
                                                        "branchName": "강남점",
                                                        "summary": "오일 필터 외 1건",
                                                        "date": "2026-12-08"
                                                    }
                                                ],
                                                "receiptPending": [
                                                    {
                                                        "soNumber": "SO-2026-0015",
                                                        "toWarehouseCode": "WH-BR-002",
                                                        "branchName": "서초점",
                                                        "summary": "브레이크 패드",
                                                        "date": "2026-12-10"
                                                    }
                                                ],
                                                "delayed": [
                                                    {
                                                        "type": "PURCHASE_ORDER",
                                                        "no": "PO-2026-0003",
                                                        "counterpart": "한빛상사",
                                                        "delayDays": 7
                                                    },
                                                    {
                                                        "type": "SALES_ORDER",
                                                        "no": "SO-2026-0009",
                                                        "counterpart": "강남점",
                                                        "delayDays": 3
                                                    }
                                                ],
                                                "unavailableServices": []
                                            }
                                            """),
                                    @ExampleObject(name = "type=DELAYED", value = """
                                            {
                                                "approvalPending": null,
                                                "receiptPending": null,
                                                "delayed": [
                                                    {
                                                        "type": "SALES_ORDER",
                                                        "no": "SO-2026-0009",
                                                        "counterpart": "강남점",
                                                        "delayDays": 3
                                                    }
                                                ],
                                                "unavailableServices": ["procurement"]
                                            }
                                            """)
                            })),

            @ApiResponse(
                    responseCode = "400",
                    description = "- `VALIDATION_ERROR`: `X-User-Role` 헤더가 없거나 `type`이 정의되지 않은 값인 경우",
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
    DashboardTodosResponse getTodos(
            @Parameter(description = "소속 유형. `HQ`만 조회 가능함. Gateway가 채움", example = "HQ")
            String tenancyType,

            @Parameter(description = "소속 코드. Gateway가 채움", example = "HQ")
            String tenancyCode,

            @Parameter(description = "사용자 역할. Procurement 호출에 그대로 전달함. Gateway가 채움", example = "HQ_MANAGER")
            String role,

            @Parameter(description = "조회할 탭. 생략하면 3탭 전부 조회하고, 보내면 그 탭만 채우고 나머지는 null임", example = "DELAYED")
            DashboardTodoType type);

    @Operation(summary = "지점 운영 요약",
            description = """
            지점 대시보드에서 자기 지점의 재고 부족, 입고 대기, 기간 내 입고 실적을 한 번에 조회함
            - 지점(`BRANCH`)만 조회 가능하고 본사(`HQ`)는 403 `FORBIDDEN`임. 조회 범위는 `X-Tenancy-Code`의 지점 창고로 고정됨
            - `from`, `to`는 도착 확인일 기준 기간이며 양 끝 날짜를 포함함. 생략하면 이번 달 1일부터 오늘까지임
            - `lowStockSkuCount`, `outOfStockSkuCount`는 Inventory에서 가져온 자기 지점 창고의 현재 재고 부족, 품절 SKU 수임
            - `awaitingReceiptCount`는 도착 확인을 기다리는 `APPROVED` 발주 수이며 기간과 무관한 현재 값임
            - `receivedOrderCount`는 기간 안에 한 개 이상 실제 수령한 `RECEIVED` 발주 수임. 부분 입고도 발주당 한 건이며 전량 미수령 발주는 제외함
            - `receivedSupplyAmount`는 발주 줄별 단가 스냅샷에 실제 수령량을 곱한 값의 합계(원)임
            - 도착 확인일이 없는 발주는 제외하며, 수령량 기록 도입 전에 완료한 발주는 기존 발주 수량으로 집계함
            - Inventory 호출이 실패하면 `lowStockSkuCount`, `outOfStockSkuCount`만 `null`이고 `unavailableServices`에 `inventory`를 넣어 200으로 응답함
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = BranchDashboardResponse.class),
                            examples = {
                                    @ExampleObject(name = "전체 성공", value = """
                                            {
                                                "lowStockSkuCount": 2,
                                                "outOfStockSkuCount": 1,
                                                "awaitingReceiptCount": 1,
                                                "receivedOrderCount": 7,
                                                "receivedSupplyAmount": 1240000,
                                                "asOf": "2026-12-16T10:30:00+09:00",
                                                "unavailableServices": []
                                            }
                                            """),
                                    @ExampleObject(name = "Inventory 조회 실패", value = """
                                            {
                                                "lowStockSkuCount": null,
                                                "outOfStockSkuCount": null,
                                                "awaitingReceiptCount": 1,
                                                "receivedOrderCount": 7,
                                                "receivedSupplyAmount": 1240000,
                                                "asOf": "2026-12-16T10:30:00+09:00",
                                                "unavailableServices": ["inventory"]
                                            }
                                            """)
                            })),

            @ApiResponse(
                    responseCode = "400",
                    description = "- `VALIDATION_ERROR`: `from`이 `to`보다 늦거나 날짜 형식(`yyyy-MM-dd`)이 아닌 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "VALIDATION_ERROR", value = """
                                    {
                                        "code": "VALIDATION_ERROR",
                                        "message": "입력값을 확인해 주세요.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                        "errors": [
                                            { "field": "from", "reason": "to보다 늦을 수 없습니다." }
                                        ]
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
                    description = "- `FORBIDDEN`: 소속이 지점(`BRANCH`)이 아닌 경우",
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
    BranchDashboardResponse getBranchSummary(
            @Parameter(description = "소속 유형. `BRANCH`만 조회 가능함. Gateway가 채움", example = "BRANCH")
            String tenancyType,

            @Parameter(description = "소속 코드. 조회할 지점 창고 코드이며 Gateway가 채움", example = "WH-BR-001")
            String tenancyCode,

            @Parameter(description = "조회 시작일(도착 확인일 기준, 포함). 생략하면 이번 달 1일임", example = "2026-12-01")
            LocalDate from,

            @Parameter(description = "조회 종료일(도착 확인일 기준, 포함). 생략하면 오늘임", example = "2026-12-16")
            LocalDate to);

    @Operation(summary = "본사 대시보드 차트",
            description = """
            본사 대시보드의 차트 3종(일별 입출고, 발주 상태별 건수, 구매 주문 상태별 건수)을 한 번에 조회함
            - 본사(`HQ`)만 조회 가능하고 지점(`BRANCH`)은 403 `FORBIDDEN`임
            - `days`는 오늘을 포함한 조회 일수이며 생략하면 7임. 1 이상 30 이하만 가능하고 벗어나면 400 `VALIDATION_ERROR`임
            - `dailyMovements`는 Inventory의 입고(`INBOUND`), 출고(`OUTBOUND`) 이력 건수를 날짜별로 센 값임. 수량 합계가 아니라 이력 건수임
            - `salesOrderStatus`는 요청일이 기간 안인 발주를 상태별로 센 값이며 건수가 없는 상태도 0으로 담음
            - `purchaseOrderStatus`는 작성일이 기간 안인 구매 주문을 상태별로 센 값임
            - 외부 차트 집계는 동시 호출 수를 제한하며 서비스별로 최대 10초 기다림. 성공한 집계만 최대 1분 재사용함
            - Inventory나 Procurement 호출이 실패하면 해당 필드만 `null`이고 `unavailableServices`에 `inventory`, `procurement`를 넣어 200으로 응답함. 일부 날짜나 상태만 담지 않음
            - `X-User-Role`은 Procurement 호출에 그대로 전달함
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = DashboardChartsResponse.class),
                            examples = {
                                    @ExampleObject(name = "전체 성공 (days=2)", value = """
                                            {
                                                "dailyMovements": [
                                                    { "date": "2026-12-15", "inbound": 9, "outbound": 4 },
                                                    { "date": "2026-12-16", "inbound": 12, "outbound": 7 }
                                                ],
                                                "salesOrderStatus": {
                                                    "REQUESTED": 3,
                                                    "APPROVED": 2,
                                                    "REJECTED": 0,
                                                    "RECEIVED": 5,
                                                    "CANCELED": 1
                                                },
                                                "purchaseOrderStatus": {
                                                    "DRAFT": 1,
                                                    "CONFIRMED": 4,
                                                    "RECEIVED": 6,
                                                    "CANCELED": 0
                                                },
                                                "unavailableServices": []
                                            }
                                            """),
                                    @ExampleObject(name = "Inventory 조회 실패", value = """
                                            {
                                                "dailyMovements": null,
                                                "salesOrderStatus": {
                                                    "REQUESTED": 3,
                                                    "APPROVED": 2,
                                                    "REJECTED": 0,
                                                    "RECEIVED": 5,
                                                    "CANCELED": 1
                                                },
                                                "purchaseOrderStatus": {
                                                    "DRAFT": 1,
                                                    "CONFIRMED": 4,
                                                    "RECEIVED": 6,
                                                    "CANCELED": 0
                                                },
                                                "unavailableServices": ["inventory"]
                                            }
                                            """)
                            })),

            @ApiResponse(
                    responseCode = "400",
                    description = """
                    - `VALIDATION_ERROR`: `days`가 1 이상 30 이하가 아니거나 숫자가 아닌 경우
                    - `VALIDATION_ERROR`: `X-User-Role` 헤더가 없는 경우""",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "VALIDATION_ERROR", value = """
                                    {
                                        "code": "VALIDATION_ERROR",
                                        "message": "입력값을 확인해 주세요.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                        "errors": [
                                            { "field": "days", "reason": "1 이상 30 이하여야 합니다." }
                                        ]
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
    DashboardChartsResponse getCharts(
            @Parameter(description = "소속 유형. `HQ`만 조회 가능함. Gateway가 채움", example = "HQ")
            String tenancyType,

            @Parameter(description = "소속 코드. Gateway가 채움", example = "HQ")
            String tenancyCode,

            @Parameter(description = "사용자 역할. Procurement 호출에 그대로 전달함. Gateway가 채움", example = "HQ_MANAGER")
            String role,

            @Parameter(description = "조회 일수. 오늘을 포함하며 1 이상 30 이하만 가능함. 생략하면 7임", example = "7")
            int days);
}
