package com.allright.serversales.salesorder.controller.docs;

import com.allright.serversales.global.exception.ErrorResponse;
import com.allright.serversales.global.response.PageResponse;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.response.SalesOrderAvailabilityResponse;
import com.allright.serversales.salesorder.dto.request.SalesOrderCancelRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderCreateRequest;
import com.allright.serversales.salesorder.dto.response.SalesOrderKpiResponse;
import com.allright.serversales.salesorder.dto.request.SalesOrderReceiveRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderRejectRequest;
import com.allright.serversales.salesorder.dto.response.SalesOrderResponse;
import com.allright.serversales.salesorder.dto.response.SalesOrderSummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "SalesOrder", description = "발주 요청(SO) 작성 · 목록 · KPI · 상세 조회 · 승인 · 거절")
public interface SalesOrderControllerDocs {

    String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Operation(summary = "발주 요청 작성",
            description = """
            지점이 본사에 부품 발주 요청(SO)을 작성함
            - `X-Tenancy-Type`이 `BRANCH`인 지점 소속만 작성 가능
            - 요청은 항상 `REQUESTED` 상태로 저장됨
            - 출고 창고는 요청 지점의 담당 창고로 정해지고, 도착 창고는 `X-Tenancy-Code`의 지점 창고임
            - 도착 희망일(`desiredDate`)은 필수이고 오늘부터 60일 후까지만 지정 가능함
            - 긴급도(`priority`)는 `NORMAL`, `URGENT` 중 하나이고 생략하면 `NORMAL`로 저장됨
            - 요청자(`requestedBy`)는 본문이 아니라 `X-Employee-Number` 헤더 값으로 저장됨
            - 라인의 품목명과 단가는 작성 시점에 Item 서비스에서 조회한 값으로 저장되고, 총액은 단가 × 수량의 합임
            - 서로 다른 SKU는 최대 50개이고, 각 라인의 수량은 1 이상 1,000,000 이하임
            - 비활성 부품은 발주할 수 없음
            - `Idempotency-Key`는 지점별로 적용되며, 같은 지점에서 같은 키와 본문으로 다시 요청하면 기존 발주를 반환함
            - 요청 메모, 도착 희망일, 긴급도와 입력 순서대로 나열한 각 줄의 SKU·수량을 비교함
            - 같은 지점에서 같은 키에 다른 본문을 보내면 409 `IDEMPOTENCY_KEY_REUSED`임
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "작성 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = SalesOrderResponse.class))),

            @ApiResponse(
                    responseCode = "400",
                    description = """
                            - `VALIDATION_ERROR`: 본문 검증에 실패한 경우 (라인이 비었거나, SKU 형식이 다르거나, 고유 SKU가 50개를 넘거나, 줄 수량이 허용 범위를 벗어나거나, 도착 희망일이 없는 경우)
                            - `VALIDATION_ERROR`: 도착 희망일이 오늘 이전이거나 60일 후보다 늦은 경우
                            - `VALIDATION_ERROR`: `Idempotency-Key` 또는 `X-Employee-Number`가 없거나 빈 값인 경우. `Idempotency-Key`는 100자, `X-Employee-Number`는 30자를 넘어도 해당함
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(name = "VALIDATION_ERROR", value = """
                                            {
                                                "code": "VALIDATION_ERROR",
                                                "message": "입력값을 확인해 주세요.",
                                                "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                                "errors": [
                                                    { "field": "lines[0].quantity", "reason": "0보다 커야 합니다" }
                                                ]
                                            }
                                            """),
                                    @ExampleObject(name = "VALIDATION_ERROR (도착 희망일 범위)", value = """
                                            {
                                                "code": "VALIDATION_ERROR",
                                                "message": "입력값을 확인해 주세요.",
                                                "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                                "errors": [
                                                    { "field": "desiredDate", "reason": "도착 희망일은 오늘부터 60일 후까지 가능합니다." }
                                                ]
                                            }
                                            """)
                            })),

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
                                    """))),

            @ApiResponse(
                    responseCode = "404",
                    description = """
                            - `ITEM_NOT_FOUND`: 요청 라인에 Item에 없거나 비활성인 SKU가 있는 경우. `errors`에 해당 라인의 위치와 이유(`존재하지 않는 SKU입니다.`, `비활성 부품입니다.`)가 담김
                            - `SUPPLY_WAREHOUSE_NOT_FOUND`: 요청 지점의 담당 창고가 없는 경우
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(name = "ITEM_NOT_FOUND", value = """
                                            {
                                                "code": "ITEM_NOT_FOUND",
                                                "message": "부품을 찾을 수 없습니다.",
                                                "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                                "errors": [
                                                    { "field": "lines[0].sku", "reason": "존재하지 않는 SKU입니다." }
                                                ]
                                            }
                                            """),
                                    @ExampleObject(name = "SUPPLY_WAREHOUSE_NOT_FOUND", value = """
                                            {
                                                "code": "SUPPLY_WAREHOUSE_NOT_FOUND",
                                                "message": "지점의 담당 창고를 찾을 수 없습니다.",
                                                "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                            }
                                            """)
                            })),

            @ApiResponse(
                    responseCode = "409",
                    description = """
                            - `IDEMPOTENCY_KEY_REUSED`: 같은 지점에서 같은 `Idempotency-Key`로 다른 본문이 들어온 경우
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "IDEMPOTENCY_KEY_REUSED", value = """
                                    {
                                        "code": "IDEMPOTENCY_KEY_REUSED",
                                        "message": "같은 요청 키로 다른 요청이 들어왔습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "503",
                    description = "- `UPSTREAM_UNAVAILABLE`: Item 또는 Inventory에 연결할 수 없거나 실패로 응답한 경우. 발주는 만들어지지 않으며 같은 요청을 다시 보내도 됨",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "UPSTREAM_UNAVAILABLE", value = """
                                    {
                                        "code": "UPSTREAM_UNAVAILABLE",
                                        "message": "연동 서비스에 일시적으로 연결할 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)))
    })
    ResponseEntity<SalesOrderResponse> create(
            @Parameter(description = "소속 유형. `BRANCH`만 작성 가능함. Gateway가 채움", example = "BRANCH")
            String tenancyType,

            @Parameter(description = "소속 코드. 작성 지점의 창고 코드이며 SO의 도착 창고가 됨. Gateway가 채움",
                    example = "WH-BR-001")
            String tenancyCode,

            @Parameter(description = "요청자 사원번호. 필수이고 30자 이하이며 SO의 요청자(`requestedBy`)로 저장됨. Gateway가 채움",
                    example = "BR003")
            @NotBlank @Size(max = 30)
            String employeeNumber,

            @Parameter(description = "지점별 중복 요청 방지용 키. 필수이고 100자 이하임. 같은 지점에서 같은 키와 본문이면 기존 발주를 반환함",
                    example = "7c1d2c1e-5b8a-4f0e-9a3d-2f6b1c9e4d10")
            @NotBlank @Size(max = 100)
            String idempotencyKey,

            @Valid
            SalesOrderCreateRequest request);

    @Operation(summary = "발주 요청 KPI",
            description = """
            발주 요청(SO) 목록 화면 상단에 보여줄 건수를 조회함
            - 본사(`HQ`)는 모든 지점을 집계함
            - 지점(`BRANCH`)은 도착 창고가 자기 지점 창고인 SO만 집계함. `approvedCount`는 도착 대기 건수임
            - `activeCount`는 `REQUESTED`와 `APPROVED` 건수의 합임
            - `delayedCount`는 도착 희망일이 지난 `APPROVED` 건수이고 Asia/Seoul 날짜 기준임
            - `receivedCount`, `canceledCount`, `rejectedCount`는 각각 `RECEIVED`, `CANCELED`, `REJECTED` 건수임
            - 요청일 기간 제한 없이 집계하므로, 기본 90일만 조회하는 목록의 건수와 다를 수 있음
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = SalesOrderKpiResponse.class))),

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
                    description = "- `FORBIDDEN`: 소속 유형이 `HQ`, `BRANCH`가 아닌 경우",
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
    SalesOrderKpiResponse getKpi(
            @Parameter(description = "소속 유형(HQ, BRANCH). Gateway가 채움", example = "BRANCH")
            String tenancyType,

            @Parameter(description = "소속 코드. 지점은 자기 지점 창고 코드임. Gateway가 채움", example = "WH-BR-001")
            String tenancyCode);

    @Operation(summary = "발주 요청 상세",
            description = """
            SO 번호로 발주 요청 한 건과 라인을 조회함
            - 취소·거절 시 처리자 사번과 한국 기준 처리일을 제공함. 해당 이력이 없는 과거 발주는 처리자와 처리일이 null임
            - 본사(`HQ`)는 모든 지점의 SO를 조회함
            - 지점(`BRANCH`)은 도착 창고가 자기 지점 창고인 SO만 조회함
            - 다른 지점의 SO는 존재 여부를 알리지 않도록 없는 SO와 같은 404 `SALES_ORDER_NOT_FOUND`로 응답함
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = SalesOrderResponse.class))),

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
                    responseCode = "404",
                    description = "- `SALES_ORDER_NOT_FOUND`: 해당 번호의 SO가 없거나, 지점 소속이 다른 지점의 SO를 조회한 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "SALES_ORDER_NOT_FOUND", value = """
                                    {
                                        "code": "SALES_ORDER_NOT_FOUND",
                                        "message": "발주 요청을 찾을 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)))
    })
    ResponseEntity<SalesOrderResponse> getDetail(
            @Parameter(description = "소속 유형. `HQ`는 전체, `BRANCH`는 자기 지점만 조회함. Gateway가 채움", example = "BRANCH")
            String tenancyType,

            @Parameter(description = "소속 코드. 지점은 자기 지점 창고 코드임. Gateway가 채움", example = "WH-BR-001")
            String tenancyCode,

            @Parameter(description = "SO 번호", example = "SO-2026-0012")
            String soNumber);

    @Operation(summary = "발주 요청 가용 재고",
            description = """
            본사가 승인 전에 발주 요청(SO)의 라인별 출고 창고 재고를 조회함
            - 본사(`HQ`)만 조회 가능함
            - `warehouseCode`를 생략하면 SO에 저장된 출고 창고(요청 지점의 담당 창고) 기준임
            - `warehouseCode`를 보내면 그 창고 기준으로 조회함
            - 재고는 Inventory에서 가져오고, 가용 재고(`availableQuantity`)는 현재고에서 예약 재고를 뺀 값임
            - 같은 SKU의 가용 재고는 발주 줄 번호 순으로 적용하며, 각 줄에서 충당하지 못한 요청 수량을 `shortageQuantity`로 반환함
            - 가용 재고가 음수이면 충당 가능한 수량은 0개로 계산함
            - 같은 SKU의 여러 줄을 화면에서 합칠 때는 `requestedQuantity`와 `shortageQuantity`를 각각 합산하고 `availableQuantity`는 한 번만 표시함
            - 조회 시점(`asOf`)의 값일 뿐이라 승인할 때 가용 재고를 다시 검증함
            - SO 상태는 검사하지 않음
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = SalesOrderAvailabilityResponse.class))),

            @ApiResponse(
                    responseCode = "400",
                    description = "- `INACTIVE_WAREHOUSE`: `warehouseCode`로 지정한 창고가 비활성인 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "INACTIVE_WAREHOUSE", value = """
                                    {
                                        "code": "INACTIVE_WAREHOUSE",
                                        "message": "비활성 창고입니다.",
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
                                    """))),

            @ApiResponse(
                    responseCode = "404",
                    description = """
                            - `SALES_ORDER_NOT_FOUND`: 해당 번호의 SO가 없는 경우
                            - `WAREHOUSE_NOT_FOUND`: `warehouseCode`로 지정한 창고가 없는 경우
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(name = "SALES_ORDER_NOT_FOUND", value = """
                                    {
                                        "code": "SALES_ORDER_NOT_FOUND",
                                        "message": "발주 요청을 찾을 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """),
                                    @ExampleObject(name = "WAREHOUSE_NOT_FOUND", value = """
                                    {
                                        "code": "WAREHOUSE_NOT_FOUND",
                                        "message": "창고를 찾을 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)
                            })),

            @ApiResponse(
                    responseCode = "503",
                    description = "- `UPSTREAM_UNAVAILABLE`: Inventory에 연결할 수 없거나, 응답에 라인의 재고가 빠져 있거나, 예상하지 못한 오류로 실패한 경우. 같은 요청을 다시 보내도 됨",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "UPSTREAM_UNAVAILABLE", value = """
                                    {
                                        "code": "UPSTREAM_UNAVAILABLE",
                                        "message": "연동 서비스에 일시적으로 연결할 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)))
    })
    SalesOrderAvailabilityResponse getAvailability(
            @Parameter(description = "소속 유형. `HQ`만 조회 가능함. Gateway가 채움", example = "HQ")
            String tenancyType,

            @Parameter(description = "소속 코드. Gateway가 채움", example = "HQ")
            String tenancyCode,

            @Parameter(description = "SO 번호", example = "SO-2026-0012")
            String soNumber,

            @Parameter(description = "조회할 창고 코드. 생략하면 SO의 출고 창고 기준임. 존재하는 활성 창고여야 함", example = "WH-HQ-001")
            String warehouseCode);

    @Operation(summary = "발주 요청 승인",
            description = """
            본사가 지점의 발주 요청(SO)을 승인하고 출고 창고의 재고를 예약함
            - 본사(`HQ`)만 승인 가능함
            - `REQUESTED` 상태의 SO만 승인 가능함
            - 출고 창고는 SO에 저장된 지점 담당 창고이고, 라인의 요청 수량 전체를 예약함
            - 출고 창고의 가용 재고(현재고 - 예약 재고)가 부족하면 409 `INSUFFICIENT_STOCK`이며 `errors`에 부족한 `SKU@창고코드`가 담김. 이때 상태는 `REQUESTED`로 유지되고 예약도 반영되지 않음
            - 승인하면 상태가 `APPROVED`가 되고 승인자(`approvedBy`)는 `X-Employee-Number`, 승인일(`approvedAt`)은 Asia/Seoul 오늘 날짜로 저장됨
            - 예약은 SO 번호로 정한 명령 ID로 조회함. 이미 반영된 예약은 다시 요청하지 않고 승인을 완료함
            - 예약 재전송은 최초 요청자의 사번을 사용하고, 발주의 승인자는 승인을 완료한 담당자로 기록함
            - 승인 진행 중에는 취소와 거절이 409 `STOCK_COMMAND_BUSY`로 제한됨. 예약 결과가 불확실하면 본사에서 승인 요청을 다시 보내야 함
            - 승인이 저장된 뒤 도착 지점의 `BRANCH_MANAGER`, `BRANCH_STAFF`에게 `SO_SHIPPED` 알림을 보냄. 알림 실패는 승인 결과에 영향 없음
            - 본문은 없음
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "승인 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = SalesOrderResponse.class))),

            @ApiResponse(
                    responseCode = "400",
                    description = "- `VALIDATION_ERROR`: `X-Employee-Number`가 없거나 빈 값이거나 30자를 넘는 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "VALIDATION_ERROR", value = """
                                    {
                                        "code": "VALIDATION_ERROR",
                                        "message": "입력값을 확인해 주세요.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                        "errors": [
                                            { "field": "employeeNumber", "reason": "크기가 0에서 30 사이여야 합니다" }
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
                                    """))),

            @ApiResponse(
                    responseCode = "404",
                    description = "- `SALES_ORDER_NOT_FOUND`: 해당 번호의 SO가 없는 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "SALES_ORDER_NOT_FOUND", value = """
                                    {
                                        "code": "SALES_ORDER_NOT_FOUND",
                                        "message": "발주 요청을 찾을 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "409",
                    description = """
                            - `INVALID_STATUS_TRANSITION`: SO가 `REQUESTED` 상태가 아닌 경우
                            - `INSUFFICIENT_STOCK`: 출고 창고의 가용 재고가 부족한 경우
                            - `CONCURRENT_MODIFICATION`: 같은 SO를 다른 요청이 먼저 처리해 저장이 충돌한 경우. SO를 다시 조회한 뒤 재시도해야 함
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(name = "INVALID_STATUS_TRANSITION", value = """
                                    {
                                        "code": "INVALID_STATUS_TRANSITION",
                                        "message": "현재 상태에서는 처리할 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """),
                                    @ExampleObject(name = "INSUFFICIENT_STOCK", value = """
                                    {
                                        "code": "INSUFFICIENT_STOCK",
                                        "message": "가용 재고가 부족합니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                        "errors": [
                                            { "field": "OIL-FLT-001@WH-HQ-001", "reason": "가용 재고가 부족합니다." }
                                        ]
                                    }
                                    """),
                                    @ExampleObject(name = "CONCURRENT_MODIFICATION", value = """
                                    {
                                        "code": "CONCURRENT_MODIFICATION",
                                        "message": "다른 요청이 처리 중입니다. 잠시 후 다시 시도해 주세요.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)
                            })),

            @ApiResponse(
                    responseCode = "503",
                    description = "- `UPSTREAM_UNAVAILABLE`: Inventory에 연결할 수 없거나, 담당 창고 조회가 본문 없이 응답하거나, 재고 예약이 예상하지 못한 오류로 실패한 경우. 상태는 `REQUESTED`로 유지되며 같은 요청을 다시 보내도 됨",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "UPSTREAM_UNAVAILABLE", value = """
                                    {
                                        "code": "UPSTREAM_UNAVAILABLE",
                                        "message": "연동 서비스에 일시적으로 연결할 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)))
    })
    SalesOrderResponse approve(
            @Parameter(description = "소속 유형. `HQ`만 승인 가능함. Gateway가 채움", example = "HQ")
            String tenancyType,

            @Parameter(description = "소속 코드. Gateway가 채움", example = "HQ")
            String tenancyCode,

            @Parameter(description = "승인자 사원번호. 필수이고 30자 이하이며 SO의 승인자(`approvedBy`)로 저장됨. Gateway가 채움",
                    example = "HQ002")
            @NotBlank @Size(max = 30)
            String employeeNumber,

            String role,

            @Parameter(description = "SO 번호", example = "SO-2026-0012")
            String soNumber);

    @Operation(summary = "발주 요청 거절",
            description = """
            본사가 지점의 발주 요청(SO)을 사유와 함께 거절함
            - 본사(`HQ`)만 거절 가능함
            - `REQUESTED` 상태의 SO만 거절 가능함
            - 거절하면 상태가 `REJECTED`가 되고 사유(`rejectReasonCode`)와 메모(`rejectMemo`)가 저장됨. 응답과 상세 조회에서 거절자 사번(`rejectedBy`)과 거절일(`rejectedAt`)을 확인할 수 있음
            - `reasonCode`는 `OUT_OF_STOCK`, `POLICY_VIOLATION`, `DUPLICATE_REQUEST`, `OTHER` 중 하나이고 필수임
            - `reasonCode`가 `OTHER`이면 `memo`가 필수이고 빈 값이면 400 `VALIDATION_ERROR`임
            - 승인과 달리 예약한 재고가 없으므로 Inventory를 호출하지 않음
            - 거절한 SO는 다시 처리할 수 없음
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "거절 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = SalesOrderResponse.class))),

            @ApiResponse(
                    responseCode = "400",
                    description = "- `VALIDATION_ERROR`: `reasonCode`가 없는 경우, `reasonCode`가 `OTHER`인데 `memo`가 없거나 빈 값인 경우, `memo`가 200자를 넘는 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "VALIDATION_ERROR", value = """
                                    {
                                        "code": "VALIDATION_ERROR",
                                        "message": "입력값을 확인해 주세요.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                        "errors": [
                                            { "field": "memo", "reason": "사유가 OTHER이면 메모가 필요합니다." }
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
                                    """))),

            @ApiResponse(
                    responseCode = "404",
                    description = "- `SALES_ORDER_NOT_FOUND`: 해당 번호의 SO가 없는 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "SALES_ORDER_NOT_FOUND", value = """
                                    {
                                        "code": "SALES_ORDER_NOT_FOUND",
                                        "message": "발주 요청을 찾을 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "409",
                    description = """
                            - `INVALID_STATUS_TRANSITION`: SO가 `REQUESTED` 상태가 아닌 경우
                            - `STOCK_COMMAND_BUSY`: 승인 예약을 처리 중이거나 결과를 확인해야 하는 경우
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "INVALID_STATUS_TRANSITION", value = """
                                    {
                                        "code": "INVALID_STATUS_TRANSITION",
                                        "message": "현재 상태에서는 처리할 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)))
    })
    SalesOrderResponse reject(
            @Parameter(description = "소속 유형. `HQ`만 거절 가능함. Gateway가 채움", example = "HQ")
            String tenancyType,

            @Parameter(description = "소속 코드. Gateway가 채움", example = "HQ")
            String tenancyCode,

            @Parameter(description = "거절 처리자 사원번호. 필수이고 30자 이하임. Gateway가 채움",
                    example = "HQ002")
            @NotBlank @Size(max = 30)
            String employeeNumber,

            String role,

            @Parameter(description = "SO 번호", example = "SO-2026-0012")
            String soNumber,

            @Valid
            SalesOrderRejectRequest request);

    @Operation(summary = "발주 요청 취소",
            description = """
            발주 요청(SO)을 취소함
            - 지점장(`BRANCH_MANAGER`)은 자기 지점의 모든 `REQUESTED` SO를 취소할 수 있음
            - 그 외 지점 사용자는 자기 지점에서 본인이 작성한 `REQUESTED` SO만 취소할 수 있음. 지점의 취소 사유는 선택임
            - 본사(`HQ`)는 `REQUESTED`와 `APPROVED` SO를 취소 가능함. 사유(`reason`)가 필수이고 비어 있으면 400 `VALIDATION_ERROR`임
            - 취소하면 상태가 `CANCELED`가 되고 사유가 `cancelReason`으로 저장됨. 응답과 상세 조회에서 취소자 사번(`canceledBy`)과 취소일(`canceledAt`)을 확인할 수 있음
            - `APPROVED` SO를 취소하면 Inventory에 예약 해제를 요청한 뒤 `CANCELED`로 바꿈. 해제가 실패하면 상태는 `APPROVED`로 유지됨
            - `REQUESTED` SO는 예약한 재고가 없으므로 Inventory를 호출하지 않음
            - `REJECTED`, `RECEIVED`, `CANCELED` SO는 취소할 수 없음
            - 다른 지점의 SO는 없는 것으로 보고 404를 응답함
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "취소 성공",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = SalesOrderResponse.class))),

            @ApiResponse(
                    responseCode = "400",
                    description = "- `VALIDATION_ERROR`: 본사가 사유 없이 취소한 경우, `reason`이 500자를 넘는 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "VALIDATION_ERROR", value = """
                                    {
                                        "code": "VALIDATION_ERROR",
                                        "message": "입력값을 확인해 주세요.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                        "errors": [
                                            { "field": "reason", "reason": "본사가 취소할 때는 사유가 필요합니다." }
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
                    description = "- `FORBIDDEN`: 지점장이 아닌 지점 사용자가 다른 사람이 작성한 SO를 취소하는 경우, 지점이 `APPROVED` SO를 취소하는 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "FORBIDDEN", value = """
                                    {
                                        "code": "FORBIDDEN",
                                        "message": "접근 권한이 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "404",
                    description = "- `SALES_ORDER_NOT_FOUND`: 해당 번호의 SO가 없거나 다른 지점의 SO인 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "SALES_ORDER_NOT_FOUND", value = """
                                    {
                                        "code": "SALES_ORDER_NOT_FOUND",
                                        "message": "발주 요청을 찾을 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "409",
                    description = """
                            - `INVALID_STATUS_TRANSITION`: SO가 `REQUESTED` 또는 `APPROVED` 상태가 아닌 경우
                            - `STOCK_COMMAND_BUSY`: 승인 예약을 처리 중이거나 도착 입고가 시작된 SO를 취소하려는 경우
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "INVALID_STATUS_TRANSITION", value = """
                                    {
                                        "code": "INVALID_STATUS_TRANSITION",
                                        "message": "현재 상태에서는 처리할 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "503",
                    description = "- `UPSTREAM_UNAVAILABLE`: `APPROVED` SO의 예약 해제 요청이 Inventory 연결 실패 등으로 실패한 경우. 상태는 `APPROVED`로 유지되며 같은 요청을 다시 보내도 됨",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "UPSTREAM_UNAVAILABLE", value = """
                                    {
                                        "code": "UPSTREAM_UNAVAILABLE",
                                        "message": "연동 서비스에 일시적으로 연결할 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)))
    })
    SalesOrderResponse cancel(
            @Parameter(description = "소속 유형. `HQ` 또는 `BRANCH`. Gateway가 채움", example = "BRANCH")
            String tenancyType,

            @Parameter(description = "소속 코드. 지점이면 자기 지점 창고 코드. Gateway가 채움", example = "WH-BR-001")
            String tenancyCode,

            @Parameter(description = "취소하는 사람의 사원번호. 필수이고 30자 이하임. APPROVED 취소 시 예약 해제의 요청자로 전달됨. Gateway가 채움",
                    example = "BR003")
            @NotBlank @Size(max = 30)
            String employeeNumber,

            @Parameter(description = "사용자 역할. Gateway가 채움", example = "BRANCH_MANAGER")
            String role,

            @Parameter(description = "SO 번호", example = "SO-2026-0012")
            String soNumber,

            @Valid
            SalesOrderCancelRequest request);

    @Operation(summary = "발주 도착 입고 확인",
            description = """
            지점이 승인된 발주 요청(SO)의 도착을 확인하고 라인별 도착 수량만큼 재고를 옮김
            - 요청한 지점(`BRANCH`)만 가능하고 본사(`HQ`)는 403 `FORBIDDEN`임
            - `APPROVED` SO만 가능함. 이미 `RECEIVED`이면 409 `ALREADY_RECEIVED`, 그 외 상태는 409 `INVALID_STATUS_TRANSITION`. 다른 지점의 SO는 없는 것으로 보고 404를 응답함
            - 첫 재고 명령 전 입고 내용을 저장하며, 이후에는 본사에서 발주를 취소할 수 없음
            - 재고 반영에 실패한 경우 같은 지점 내 다른 담당자도 동일한 입고 내용으로 재시도 가능함
            - 재시도 시 재고 명령은 최초 담당자로 재전송하고, 발주의 입고 확인자는 처리를 완료한 담당자로 기록함
            - 본문을 생략하면 승인 수량 전량을 오늘 도착 창고로 받은 것으로 처리함
            - 본문을 보내면 승인된 모든 라인의 `receivedQuantity`(0~승인 수량)를 한 번씩 보내야 함
            - 승인 수량과 다른 라인이 하나라도 있으면 `discrepancyReasonCode`(`MISSING`, `DAMAGED`, `OTHER`)가 필수이고, `OTHER`면 `memo`도 필수임. 차이가 없으면 사유와 메모는 저장하지 않음
            - 모든 라인을 0으로 받아도 사유가 있으면 처리되며 지점 재고는 늘지 않고 예약만 풀림
            - 부분 입고와 전량 미수령도 예약을 해제한 뒤 기존 발주를 `RECEIVED`로 종료함. 미수령분이 필요하면 새 발주를 작성해야 함
            - `receivingWarehouseCode`는 자기 지점 창고만 가능하고 생략하면 발주의 도착 창고임
            - `receivedDate`는 승인일부터 오늘까지 가능하고 생략하면 최초 요청일(Asia/Seoul)임
            - Inventory 처리 순서: 출고 창고에서 받은 수량만큼 현재고·예약 차감, 받지 못한 수량만큼 예약 해제, 수신 창고에 받은 수량만큼 증가. 모두 성공하면 `RECEIVED`로 바꿈
            - Inventory 요청은 SO 번호로 고정한 명령 ID를 쓰므로 실패 후 같은 본문으로 다시 보내도 재고가 한 번만 반영됨
            - 어느 요청이든 실패하면 상태는 `APPROVED`로 유지됨
            - 수량 차이가 있으면 저장 뒤 `HQ_MANAGER`에게 `SO_RECEIVED_WITH_DISCREPANCY` 알림을 보냄. 알림 실패는 결과에 영향 없음
            - `X-Employee-Number`는 도착 확인자(`receivedBy`)로 저장되고 재고 이동의 처리자로 전달됨
            """)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "입고 확인 성공. 상태는 `RECEIVED`임",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = SalesOrderResponse.class))),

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
                    responseCode = "400",
                    description = """
                            - `VALIDATION_ERROR`: 본문 형식 오류, 라인 누락·중복·없는 라인 번호, `OTHER` 사유에 메모 없음, 다른 지점 수신 창고, 범위를 벗어난 도착일
                            - `QUANTITY_EXCEEDS_APPROVED`: 도착 수량이 승인 수량보다 많은 경우. `errors`에 해당 라인이 담김
                            - `DISCREPANCY_REASON_REQUIRED`: 승인 수량과 다른 라인이 있는데 차이 사유가 없는 경우
                            - `INACTIVE_WAREHOUSE`: 수신 창고가 비활성인 경우
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(name = "QUANTITY_EXCEEDS_APPROVED", value = """
                                    {
                                        "code": "QUANTITY_EXCEEDS_APPROVED",
                                        "message": "도착 수량이 승인 수량보다 많습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                        "errors": [
                                            { "field": "lines[0].receivedQuantity", "reason": "승인 수량 50보다 많습니다." }
                                        ]
                                    }
                                    """),
                                    @ExampleObject(name = "DISCREPANCY_REASON_REQUIRED", value = """
                                    {
                                        "code": "DISCREPANCY_REASON_REQUIRED",
                                        "message": "승인 수량과 다르게 받으면 차이 사유가 필요합니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)
                            })),

            @ApiResponse(
                    responseCode = "403",
                    description = "- `FORBIDDEN`: 본사가 입고를 확인하는 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "FORBIDDEN", value = """
                                    {
                                        "code": "FORBIDDEN",
                                        "message": "접근 권한이 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "404",
                    description = "- `SALES_ORDER_NOT_FOUND`: 해당 번호의 SO가 없거나 다른 지점의 SO인 경우",
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "SALES_ORDER_NOT_FOUND", value = """
                                    {
                                        "code": "SALES_ORDER_NOT_FOUND",
                                        "message": "발주 요청을 찾을 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """))),

            @ApiResponse(
                    responseCode = "409",
                    description = """
                            - `ALREADY_RECEIVED`: 같은 지점의 다른 사용자가 먼저 도착을 확인한 경우
                            - `INVALID_STATUS_TRANSITION`: SO가 `APPROVED`, `RECEIVED`가 아닌 경우
                            - `CONCURRENT_MODIFICATION`: 같은 SO를 다른 요청이 먼저 처리해 저장이 충돌한 경우. SO를 다시 조회한 뒤 재시도해야 함
                            - `STOCK_COMMAND_BUSY`: 같은 SO의 재고 반영이 처리 중이거나 저장한 입고 내용과 다른 경우. 최초 요청과 동일한 내용으로 재시도해야 함
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(name = "INVALID_STATUS_TRANSITION", value = """
                                    {
                                        "code": "INVALID_STATUS_TRANSITION",
                                        "message": "현재 상태에서는 처리할 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """),
                                    @ExampleObject(name = "CONCURRENT_MODIFICATION", value = """
                                    {
                                        "code": "CONCURRENT_MODIFICATION",
                                        "message": "다른 요청이 처리 중입니다. 잠시 후 다시 시도해 주세요.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)
                            })),

            @ApiResponse(
                    responseCode = "503",
                    description = """
                            - `STOCK_RESULT_PENDING`: Inventory 응답이 없어 재고 반영 여부를 알 수 없는 경우. 상태는 `APPROVED`로 유지되며 같은 본문으로 다시 보내야 함
                            - `UPSTREAM_UNAVAILABLE`: Inventory가 실패로 응답한 경우. 상태는 `APPROVED`로 유지되며 같은 요청을 다시 보내도 됨
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(name = "UPSTREAM_UNAVAILABLE", value = """
                                    {
                                        "code": "UPSTREAM_UNAVAILABLE",
                                        "message": "연동 서비스에 일시적으로 연결할 수 없습니다.",
                                        "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                    }
                                    """)))
    })
    SalesOrderResponse receive(
            @Parameter(description = "소속 유형. `BRANCH`만 가능함. Gateway가 채움", example = "BRANCH")
            String tenancyType,

            @Parameter(description = "소속 코드. 자기 지점 창고 코드. Gateway가 채움", example = "WH-BR-001")
            String tenancyCode,

            @Parameter(description = "입고를 확인하는 사람의 사원번호. 필수이고 30자 이하임. 재고 이동의 처리자로 전달됨. Gateway가 채움",
                    example = "BR003")
            @NotBlank @Size(max = 30)
            String employeeNumber,

            @Parameter(description = "SO 번호", example = "SO-2026-0012")
            String soNumber,

            @Valid
            SalesOrderReceiveRequest request);

    @Operation(summary = "발주 요청 목록",
            description = """
            조건에 맞는 발주 요청(SO)을 페이지로 조회함
            - 본사(`HQ`)는 모든 지점의 SO를 조회하고 `branchCode`로 지점을 고를 수 있음
            - 지점(`BRANCH`)은 도착 창고가 자기 지점 창고인 SO만 조회함. `branchCode`를 보내도 무시함
            - `statuses`는 콤마로 여러 개를 보낼 수 있고, 생략하면 `CANCELED`, `REJECTED`를 제외함
            - `keyword`는 SO 번호 또는 지점 창고 코드의 부분 일치(대소문자 무시)임. 부품명, 지점명 검색은 지원하지 않음
            - `sku`는 해당 SKU 라인이 하나라도 있는 SO를 조회함(정확 일치)
            - `delayed`는 도착 희망일이 지난 `APPROVED` 상태를 지연으로 봄
            - `from`, `to`는 요청일 기준이고 양 끝 날짜를 포함하며 Asia/Seoul 기준임
            - `to`를 생략하면 오늘, `from`을 생략하면 `to`의 90일 전임
            - 조회 기간은 최대 365일
            - `sort`는 `requestedAt`, `desiredDate`, `totalQuantity`, `priority` 중 하나에 `,asc|desc`를 붙인 형식임
            - `sort`를 생략하면 `requestedAt,desc`이고 방향을 생략하면 오름차순임
            - 범위를 벗어난 `page`는 빈 `content`를 반환함
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),

            @ApiResponse(
                    responseCode = "400",
                    description = """
                            - `VALIDATION_ERROR`: `page`, `size`, `sort`, `statuses`, `priority`, `delayed`, 날짜 형식이 올바르지 않은 경우
                            - `VALIDATION_ERROR`: `from`이 `to`보다 늦은 경우
                            - `PERIOD_TOO_LONG`: 조회 기간이 365일을 넘는 경우
                            """,
                    content = @Content(
                            mediaType = JSON,
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(name = "VALIDATION_ERROR", value = """
                                            {
                                                "code": "VALIDATION_ERROR",
                                                "message": "입력값을 확인해 주세요.",
                                                "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47",
                                                "errors": [
                                                    { "field": "from", "reason": "to보다 늦을 수 없습니다." }
                                                ]
                                            }
                                            """),
                                    @ExampleObject(name = "PERIOD_TOO_LONG", value = """
                                            {
                                                "code": "PERIOD_TOO_LONG",
                                                "message": "조회 기간은 최대 365일입니다.",
                                                "traceId": "3f2c8a1e-7b4d-4e9a-9c21-5d6f0b8e1a47"
                                            }
                                            """)
                            })),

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
                    description = "- `FORBIDDEN`: 소속 유형이 `HQ`, `BRANCH`가 아닌 경우",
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
    PageResponse<SalesOrderSummaryResponse> search(
            @Parameter(description = "소속 유형(HQ, BRANCH). Gateway가 채움", example = "HQ")
            String tenancyType,

            @Parameter(description = "소속 코드. 지점은 자기 지점 창고 코드임. Gateway가 채움", example = "HQ")
            String tenancyCode,

            @Parameter(description = "SO 번호 또는 지점 창고 코드 검색어", example = "SO-2026")
            String keyword,

            @Parameter(description = "상태 목록. 생략하면 취소, 거절 제외", example = "APPROVED")
            List<SalesOrderStatus> statuses,

            @Parameter(description = "지점 창고 코드. 본사 요청에만 적용됨", example = "WH-BR-001")
            String branchCode,

            @Parameter(description = "부품 SKU", example = "OIL-FLT-001")
            String sku,

            @Parameter(description = "긴급도", example = "URGENT")
            SalesOrderPriority priority,

            @Parameter(description = "지연 여부", example = "true")
            Boolean delayed,

            @Parameter(description = "요청일 조회 시작일", example = "2026-11-01")
            LocalDate from,

            @Parameter(description = "요청일 조회 종료일", example = "2026-11-30")
            LocalDate to,

            @Parameter(description = "페이지 번호. 0부터 시작함", example = "0")
            int page,

            @Parameter(description = "페이지 크기. 1~100", example = "20")
            int size,

            @Parameter(description = "정렬", example = "requestedAt,desc")
            String sort);
}
