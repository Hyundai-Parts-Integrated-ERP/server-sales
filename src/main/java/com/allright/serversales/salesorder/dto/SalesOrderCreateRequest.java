package com.allright.serversales.salesorder.dto;

import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;

@Schema(description = "발주 요청 작성 요청")
public record SalesOrderCreateRequest(
        @Schema(description = "요청 메모. 없으면 null", example = "정기 보충 발주", maxLength = 200,
                nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        @Size(max = 200) String note,

        @Schema(description = "도착 희망일. 요청일(오늘)부터 60일 후까지 지정 가능하고 범위를 벗어나면 400 `VALIDATION_ERROR`임",
                example = "2026-12-15", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull LocalDate desiredDate,

        @Schema(description = "긴급도. `NORMAL`, `URGENT` 중 하나이고 생략하면 `NORMAL`로 저장됨",
                example = "URGENT", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        SalesOrderPriority priority,

        @Schema(description = "요청 라인. 서로 다른 SKU는 최대 50개이며 입력 순서대로 `lineNo`가 붙음",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty List<@NotNull @Valid Line> lines
        ) {

    public String sha256() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Schema(description = "발주 요청 라인")
    public record Line(
            @Schema(description = "품목 SKU. 영문 대문자, 숫자, 하이픈만 가능하고 Item에 없는 SKU면 404 `ITEM_NOT_FOUND`",
                    example = "OIL-FLT-001", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Pattern(regexp = "^[A-Z0-9-]+$") String sku,

            @Schema(description = "요청 수량. 1 이상 1,000,000 이하", example = "50", minimum = "1", maximum = "1000000",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @Positive @Max(1_000_000) int quantity
    ) {}
}
