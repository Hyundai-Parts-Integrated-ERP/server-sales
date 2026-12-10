package com.allright.serversales.global.response;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.domain.Page;

import java.util.List;

@Schema(description = "페이지 응답")
public record PageResponse<T>(
        @Schema(description = "현재 페이지의 항목 목록")
        List<T> content,

        @Schema(description = "페이지 번호. 0부터 시작함", example = "0")
        int page,

        @Schema(description = "페이지 크기", example = "20")
        int size,

        @Schema(description = "전체 항목 수", example = "137")
        long totalElements,

        @Schema(description = "전체 페이지 수. 결과가 없으면 0임", example = "7")
        int totalPages
) {

    // 전체 목록에서 요청한 페이지만 잘라냄. 범위를 벗어난 페이지는 빈 목록
    public static <T> PageResponse<T> of(List<T> all, int page, int size) {
        int from = (int) Math.min((long)page * size, all.size());
        int to = (int) Math.min((long) from + size, all.size());
        int totalPages = (int) Math.ceil((double) all.size() / size);
        return new PageResponse<>(all.subList(from, to), page, size, all.size(), totalPages);
    }

    // DB에서 이미 페이지로 조회한 결과를 변환
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
