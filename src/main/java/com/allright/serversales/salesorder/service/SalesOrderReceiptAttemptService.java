package com.allright.serversales.salesorder.service;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class SalesOrderReceiptAttemptService {

    private final SalesOrderRepository salesOrderRepository;
    private final JdbcClient jdbcClient;

    // Inventory에서 일부만 반영된 뒤 Sales 트랜잭션이 롤백되어도 입고 요청은 남아야 함
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Attempt begin(String soNumber, String requestHash, String employeeNumber, LocalDate receivedDate) {
        var order = salesOrderRepository.findBySoNumberForUpdate(soNumber)
                .orElseThrow(() -> new BusinessException(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));
        if (order.getStatus() == SalesOrderStatus.RECEIVED) {
            throw new BusinessException(SalesOrderErrorCode.ALREADY_RECEIVED);
        }
        if (order.getStatus() != SalesOrderStatus.APPROVED) {
            throw new BusinessException(SalesOrderErrorCode.INVALID_STATUS_TRANSITION);
        }

        var existing = jdbcClient.sql("""
                SELECT request_hash, performed_by, received_at
                FROM sales_order_receipt_attempts WHERE so_number = :soNumber
                """)
                .param("soNumber", soNumber)
                .query((rs, rowNum) -> new StoredAttempt(rs.getString("request_hash"),
                        new Attempt(rs.getString("performed_by"), rs.getObject("received_at", LocalDate.class))))
                .optional();
        if (existing.isPresent()) {
            StoredAttempt stored = existing.get();
            if (!stored.requestHash().equals(requestHash)) {
                throw new BusinessException(SalesOrderErrorCode.STOCK_COMMAND_BUSY);
            }
            return stored.attempt();
        }

        jdbcClient.sql("""
                INSERT INTO sales_order_receipt_attempts (so_number, request_hash, performed_by, received_at)
                VALUES (:soNumber, :requestHash, :employeeNumber, :receivedDate)
                """)
                .param("soNumber", soNumber)
                .param("requestHash", requestHash)
                .param("employeeNumber", employeeNumber)
                .param("receivedDate", receivedDate)
                .update();
        return new Attempt(employeeNumber, receivedDate);
    }

    // 취소의 발주 행 잠금 안에서 호출해 입고 시작과 취소를 직렬화함
    public boolean exists(String soNumber) {
        return jdbcClient.sql("SELECT EXISTS (SELECT 1 FROM sales_order_receipt_attempts WHERE so_number = :soNumber)")
                .param("soNumber", soNumber)
                .query(Boolean.class)
                .single();
    }

    public record Attempt(String performedBy, LocalDate receivedDate) {
    }

    private record StoredAttempt(String requestHash, Attempt attempt) {
    }
}
