package com.allright.serversales.salesorder.service;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.event.SalesOrderApprovedEvent;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class SalesOrderApprovalTransactions {

    private final SalesOrderRepository salesOrderRepository;
    private final JdbcClient jdbcClient;
    private final ApplicationEventPublisher eventPublisher;
    private final SalesOrderActivityService salesOrderActivityService;

    @Transactional
    public Attempt begin(String soNumber, String employeeNumber) {
        SalesOrder order = lockRequestedOrder(soNumber);
        var existing = jdbcClient.sql("""
                UPDATE sales_order_approval_attempts SET retried = TRUE
                WHERE so_number = :soNumber RETURNING performed_by
                """)
                .param("soNumber", soNumber)
                .query(String.class)
                .optional();
        if (existing.isEmpty()) {
            jdbcClient.sql("""
                    INSERT INTO sales_order_approval_attempts (so_number, performed_by)
                    VALUES (:soNumber, :employeeNumber)
                    """)
                    .param("soNumber", soNumber)
                    .param("employeeNumber", employeeNumber)
                    .update();
        }
        Hibernate.initialize(order.getLines());
        return new Attempt(order, existing.orElse(employeeNumber), existing.isEmpty());
    }

    @Transactional
    public SalesOrder complete(String soNumber, String employeeNumber, LocalDate approvedDate, String traceId) {
        SalesOrder order = lockRequestedOrder(soNumber);
        order.approve(employeeNumber, approvedDate);
        salesOrderActivityService.record(order.getSoNumber(), employeeNumber, SalesOrderStatus.APPROVED);
        Hibernate.initialize(order.getLines());
        eventPublisher.publishEvent(new SalesOrderApprovedEvent(
                order.getSoNumber(), order.getToWarehouseCode(), employeeNumber, traceId));
        return order;
    }

    @Transactional
    public void discardFirstAttempt(String soNumber) {
        // 다른 요청이 이미 재시도했으면 여전히 예약이 반영될 수 있으므로 진행 기록을 유지함
        salesOrderRepository.findBySoNumberForUpdate(soNumber);
        jdbcClient.sql("""
                DELETE FROM sales_order_approval_attempts WHERE so_number = :soNumber AND NOT retried
                """)
                .param("soNumber", soNumber)
                .update();
    }

    // 발주 행을 잠근 취소와 거절 흐름에서 호출함
    public boolean isPending(String soNumber) {
        return jdbcClient.sql("SELECT EXISTS (SELECT 1 FROM sales_order_approval_attempts WHERE so_number = :soNumber)")
                .param("soNumber", soNumber)
                .query(Boolean.class)
                .single();
    }

    private SalesOrder lockRequestedOrder(String soNumber) {
        SalesOrder order = salesOrderRepository.findBySoNumberForUpdate(soNumber)
                .orElseThrow(() -> new BusinessException(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));
        if (!order.isRequested()) {
            throw new BusinessException(SalesOrderErrorCode.INVALID_STATUS_TRANSITION);
        }
        return order;
    }

    public record Attempt(SalesOrder order, String performedBy, boolean first) {
    }
}
