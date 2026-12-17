package com.allright.serversales.salesorder.exception;

import com.allright.serversales.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum SalesOrderErrorCode implements ErrorCode {

    ITEM_NOT_FOUND(
            HttpStatus.NOT_FOUND, "ITEM_NOT_FOUND", "부품을 찾을 수 없습니다."),
    SUPPLY_WAREHOUSE_NOT_FOUND(
            HttpStatus.NOT_FOUND, "SUPPLY_WAREHOUSE_NOT_FOUND", "지점의 담당 창고를 찾을 수 없습니다."),
    WAREHOUSE_NOT_FOUND(
            HttpStatus.NOT_FOUND, "WAREHOUSE_NOT_FOUND", "창고를 찾을 수 없습니다."),
    INACTIVE_WAREHOUSE(
            HttpStatus.BAD_REQUEST, "INACTIVE_WAREHOUSE", "비활성 창고입니다."),
    SALES_ORDER_NOT_FOUND(
            HttpStatus.NOT_FOUND, "SALES_ORDER_NOT_FOUND", "발주 요청을 찾을 수 없습니다."),
    INVALID_STATUS_TRANSITION(
            HttpStatus.CONFLICT, "INVALID_STATUS_TRANSITION", "현재 상태에서는 처리할 수 없습니다."),
    INSUFFICIENT_STOCK(
            HttpStatus.CONFLICT, "INSUFFICIENT_STOCK", "가용 재고가 부족합니다."),
    IDEMPOTENCY_KEY_REUSED(
            HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", "같은 요청 키로 다른 요청이 들어왔습니다."),
    ALREADY_RECEIVED(
            HttpStatus.CONFLICT, "ALREADY_RECEIVED", "이미 도착 확인된 발주입니다."),
    QUANTITY_EXCEEDS_APPROVED(
            HttpStatus.BAD_REQUEST, "QUANTITY_EXCEEDS_APPROVED", "도착 수량이 승인 수량보다 많습니다."),
    DISCREPANCY_REASON_REQUIRED(
            HttpStatus.BAD_REQUEST, "DISCREPANCY_REASON_REQUIRED", "승인 수량과 다르게 받으면 차이 사유가 필요합니다."),
    STOCK_COMMAND_BUSY(
            HttpStatus.CONFLICT, "STOCK_COMMAND_BUSY", "같은 발주의 재고 반영이 처리 중이거나 다른 내용으로 처리되어 있습니다."),
    STOCK_RESULT_PENDING(
            HttpStatus.SERVICE_UNAVAILABLE, "STOCK_RESULT_PENDING", "재고 반영 결과를 확인하지 못했습니다. 같은 요청으로 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}