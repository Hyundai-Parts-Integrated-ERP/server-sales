package com.allright.serversales.global.exception;

import com.allright.serversales.global.exception.BusinessException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ElementKind;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Object> handleBusinessException(BusinessException exception, WebRequest request) {
        return respond(exception, exception.getErrorCode(), exception.getErrors(), request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> handleConstraintViolation(
            ConstraintViolationException exception, WebRequest request
    ) {
        var violations = exception.getConstraintViolations();
        boolean parameterViolations = !violations.isEmpty() && violations.stream().allMatch(violation ->
                StreamSupport.stream(violation.getPropertyPath().spliterator(), false)
                        .anyMatch(node -> node.getKind() == ElementKind.PARAMETER));

        if (!parameterViolations) {
            return handleUnexpectedException(exception, request);
        }

        var errors = violations.stream()
                .map(violation -> new ErrorResponse.FieldViolation(
                        violation.getPropertyPath().toString(), violation.getMessage()))
                .toList();
        return respond(exception, CommonErrorCode.VALIDATION_ERROR, errors, request);
    }

    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<Object> handleConcurrencyFailure(
            ConcurrencyFailureException exception, WebRequest request
    ) {
        return respond(exception, CommonErrorCode.CONCURRENT_MODIFICATION, List.of(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpectedException(Exception exception, WebRequest request) {
        return respond(exception, CommonErrorCode.INTERNAL_ERROR, List.of(), request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request
    ) {
        CommonErrorCode errorCode = switch (status.value()) {
            case 400 -> CommonErrorCode.VALIDATION_ERROR;
            case 401 -> CommonErrorCode.UNAUTHENTICATED;
            case 403 -> CommonErrorCode.FORBIDDEN;
            case 404 -> CommonErrorCode.RESOURCE_NOT_FOUND;
            case 405 -> CommonErrorCode.METHOD_NOT_ALLOWED;
            case 406 -> CommonErrorCode.NOT_ACCEPTABLE;
            case 413 -> CommonErrorCode.CONTENT_TOO_LARGE;
            case 415 -> CommonErrorCode.UNSUPPORTED_MEDIA_TYPE;
            case 503 -> CommonErrorCode.SERVICE_UNAVAILABLE;
            default -> status.is4xxClientError() ? CommonErrorCode.REQUEST_ERROR : CommonErrorCode.INTERNAL_ERROR;
        };

        List<ErrorResponse.FieldViolation> errors =
                status.value() == HttpStatus.BAD_REQUEST.value() ? validationErrors(exception) : List.of();
        return respond(exception, errorCode, headers, status, errors, request);
    }

    private List<ErrorResponse.FieldViolation> validationErrors(Exception exception) {
        if (exception instanceof MethodArgumentNotValidException validation) {
            return validation.getBindingResult().getAllErrors().stream()
                    .map(error -> fieldViolation(error.getObjectName(), error))
                    .toList();
        }
        if (exception instanceof HandlerMethodValidationException validation) {
            return validation.getParameterValidationResults().stream()
                    .flatMap(result -> {
                        var parameter = result.getMethodParameter();
                        String name = parameter.getParameterName();
                        String field = name != null ? name : "arg" + parameter.getParameterIndex();
                        return result.getResolvableErrors().stream().map(error -> fieldViolation(field, error));
                    })
                    .toList();
        }
        if (exception instanceof MissingServletRequestParameterException missing) {
            return List.of(new ErrorResponse.FieldViolation(missing.getParameterName(), "필수 입력값입니다."));
        }
        if (exception instanceof MethodArgumentTypeMismatchException mismatch) {
            return List.of(new ErrorResponse.FieldViolation(mismatch.getName(), "입력값 형식이 올바르지 않습니다."));
        }

        return List.of();
    }

    private ErrorResponse.FieldViolation fieldViolation(String field, MessageSourceResolvable error) {
        String reason = error.getDefaultMessage();
        if (error instanceof FieldError fieldError) {
            field = fieldError.getField();
            if (fieldError.isBindingFailure()) {
                reason = "입력값 형식이 올바르지 않습니다.";
            }
        }
        return new ErrorResponse.FieldViolation(field, reason != null ? reason : "입력값을 확인해 주세요.");
    }

    private ResponseEntity<Object> respond(
            Exception exception, ErrorCode errorCode, List<ErrorResponse.FieldViolation> errors, WebRequest request
    ) {
        return respond(exception, errorCode, HttpHeaders.EMPTY, errorCode.getStatus(), errors, request);
    }

    private ResponseEntity<Object> respond(
            Exception exception, ErrorCode errorCode, HttpHeaders headers, HttpStatusCode status,
            List<ErrorResponse.FieldViolation> errors, WebRequest request
    ) {
        String traceId = MDC.get("traceId");
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString();
        }

        var event = status.is5xxServerError() ? log.atError().setCause(exception) : log.atDebug();
        event.addKeyValue("traceId", traceId)
                .addKeyValue("code", errorCode.getCode())
                .addKeyValue("status", status.value())
                .addKeyValue("exceptionType", exception.getClass().getSimpleName())
                .log("request_failed");

        var response = new ErrorResponse(errorCode.getCode(), errorCode.getMessage(), traceId, errors);
        HttpHeaders responseHeaders = HttpHeaders.copyOf(headers);
        responseHeaders.setContentType(MediaType.APPLICATION_JSON);
        return super.handleExceptionInternal(exception, response, responseHeaders, status, request);
    }
}
