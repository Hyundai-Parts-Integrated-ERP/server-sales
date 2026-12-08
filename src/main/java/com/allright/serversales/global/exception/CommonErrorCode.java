package com.allright.serversales.global.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum CommonErrorCode implements ErrorCode {

    VALIDATION_ERROR(
            HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "입력값을 확인해 주세요."),
    REQUEST_ERROR(
            HttpStatus.BAD_REQUEST, "REQUEST_ERROR", "요청을 처리할 수 없습니다."),
    PERIOD_TOO_LONG(
            HttpStatus.BAD_REQUEST, "PERIOD_TOO_LONG", "조회 기간은 최대 365일입니다."),
    UNAUTHENTICATED(
            HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "인증이 필요합니다."),
    FORBIDDEN(
            HttpStatus.FORBIDDEN, "FORBIDDEN", "접근 권한이 없습니다."),
    RESOURCE_NOT_FOUND(
            HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "요청한 대상을 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(
            HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "지원하지 않는 HTTP 메서드입니다."),
    NOT_ACCEPTABLE(
            HttpStatus.NOT_ACCEPTABLE, "NOT_ACCEPTABLE", "요청한 응답 형식을 제공할 수 없습니다."),
    CONCURRENT_MODIFICATION(
            HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION", "다른 요청이 처리 중입니다. 잠시 후 다시 시도해 주세요."),
    CONTENT_TOO_LARGE(
            HttpStatus.CONTENT_TOO_LARGE, "CONTENT_TOO_LARGE", "요청 크기가 허용 범위를 초과했습니다."),
    UNSUPPORTED_MEDIA_TYPE(
            HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "지원하지 않는 요청 형식입니다."),
    SERVICE_UNAVAILABLE(
            HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "일시적으로 요청을 처리할 수 없습니다."),
    UPSTREAM_UNAVAILABLE(
            HttpStatus.SERVICE_UNAVAILABLE, "UPSTREAM_UNAVAILABLE", "연동 서비스에 일시적으로 연결할 수 없습니다."),
    INTERNAL_ERROR(
            HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "서버 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
