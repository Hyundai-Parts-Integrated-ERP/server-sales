package com.allright.serversales.salesorder.controller.docs;

import com.allright.serversales.global.exception.ErrorResponse;
import com.allright.serversales.salesorder.dto.SalesOrderCreateRequest;
import com.allright.serversales.salesorder.dto.SalesOrderResponse;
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

@Tag(name = "SalesOrder", description = "발주 요청(SO) 작성 · 상세 조회")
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
            - 라인의 품목명과 단가는 작성 시점 값으로 저장되고, 총액은 단가 × 수량의 합임
            - 같은 `Idempotency-Key`와 같은 본문으로 다시 요청하면 새로 만들지 않고 이전 결과를 같은 형식으로 돌려줌
            - 같은 `Idempotency-Key`에 다른 본문을 보내면 409 `IDEMPOTENCY_KEY_REUSED`임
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
                            - `VALIDATION_ERROR`: 본문 검증에 실패한 경우 (라인이 비었거나, SKU 형식이 다르거나, 수량이 1 미만이거나, 도착 희망일이 없는 경우)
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
                            - `ITEM_NOT_FOUND`: 요청 라인에 Item에 없는 SKU가 있는 경우. `errors`에 해당 라인의 위치가 담김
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
                            - `IDEMPOTENCY_KEY_REUSED`: 같은 `Idempotency-Key`로 다른 본문이 들어온 경우
                            - `IDEMPOTENCY_KEY_REUSED`: 같은 `Idempotency-Key`로 만들어진 발주가 다른 지점의 것인 경우. 이전 결과는 돌려주지 않음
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

            @Parameter(description = "중복 요청 방지용 키. 필수이고 100자 이하임. 같은 키와 같은 본문이면 이전 결과를 돌려줌",
                    example = "7c1d2c1e-5b8a-4f0e-9a3d-2f6b1c9e4d10")
            @NotBlank @Size(max = 100)
            String idempotencyKey,

            @Valid
            SalesOrderCreateRequest request);

    @Operation(summary = "발주 요청 상세",
            description = """
            SO 번호로 발주 요청 한 건과 라인을 조회함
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
}
