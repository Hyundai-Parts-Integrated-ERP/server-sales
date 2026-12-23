package com.allright.serversales.salesorder.service;

import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.salesorder.client.StockClient;
import com.allright.serversales.salesorder.domain.RejectReason;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.request.SalesOrderCancelRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderRejectRequest;
import com.allright.serversales.salesorder.event.SalesOrderApprovedEvent;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@RecordApplicationEvents
class SalesOrderApprovalRecoveryTest {

    private static final Tenancy HQ = new Tenancy("HQ", "HQ");
    private static final String FIRST_EMPLOYEE = "HQ001";
    private static final String FINISHING_EMPLOYEE = "HQ002";

    @Autowired
    private SalesOrderService salesOrderService;

    @Autowired
    private SalesOrderRepository salesOrderRepository;

    @Autowired
    private Clock clock;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoBean
    private StockClient stockClient;

    @MockitoSpyBean
    private SalesOrderApprovalTransactions approvalTransactions;

    @Autowired
    private ApplicationEvents events;

    private SalesOrder order;

    @BeforeEach
    void saveRequestedOrder() {
        String suffix = UUID.randomUUID().toString().substring(0, 12);
        LocalDate today = LocalDate.now(clock);
        order = SalesOrder.request("SO-TEST-" + suffix, "WH-HQ-001", "WH-BR-TEST", today,
                SalesOrderPriority.NORMAL, today, "BR001", null, "approve-" + suffix, "hash");
        order.addLine("SKU-1", "부품", 100L, 2);
        order = salesOrderRepository.saveAndFlush(order);
    }

    @AfterEach
    void deleteFixture() {
        if (order != null && order.getId() != null) {
            jdbcClient.sql("DELETE FROM sales_order_activities WHERE order_number = :orderNumber")
                    .param("orderNumber", order.getSoNumber())
                    .update();
            salesOrderRepository.deleteById(order.getId());
        }
    }

    @Test
    @DisplayName("승인 시 예약 조회와 요청 모두 Sales DB 트랜잭션 밖에서 호출한다")
    void approve_reservesStockOutsideSalesTransaction() {
        when(stockClient.isReservationCommitted(order.getSoNumber())).thenAnswer(invocation -> {
            assertNoSalesTransaction();
            return false;
        });
        doAnswer(invocation -> {
            assertNoSalesTransaction();
            SalesOrder reservationOrder = invocation.getArgument(0);
            assertThat(reservationOrder.getLines()).hasSize(1);
            return null;
        }).when(stockClient).reserve(any(SalesOrder.class), eq(FIRST_EMPLOYEE));

        var response = salesOrderService.approve(HQ, FIRST_EMPLOYEE, "HQ_MANAGER", order.getSoNumber());
        assertThat(response.status()).isEqualTo("APPROVED");
        assertThat(response.lines()).hasSize(1);
        assertThat(events.stream(SalesOrderApprovedEvent.class).map(SalesOrderApprovedEvent::approvedBy))
                .containsExactly(FIRST_EMPLOYEE);
        assertThat(approvedActivityEmployees()).containsExactly(FIRST_EMPLOYEE);
    }

    @Test
    @DisplayName("예약 후 승인 저장이 실패하면 이미 반영된 예약을 조회해 다른 담당자가 승인을 완료한다")
    void approve_committedReservationAfterSaveFailure_completedByAnotherEmployee() {
        String soNumber = order.getSoNumber();
        when(stockClient.isReservationCommitted(soNumber)).thenReturn(false, true);
        doThrow(new BusinessException(CommonErrorCode.CONCURRENT_MODIFICATION))
                .when(approvalTransactions).complete(eq(soNumber), eq(FIRST_EMPLOYEE), any(), anyString());

        assertThatThrownBy(() -> salesOrderService.approve(HQ, FIRST_EMPLOYEE, "HQ_MANAGER", soNumber))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.CONCURRENT_MODIFICATION));
        assertThat(salesOrderRepository.findBySoNumber(soNumber).orElseThrow().isRequested()).isTrue();
        assertThat(approvedActivityEmployees()).isEmpty();
        assertApprovalInProgressBlocksStatusChanges();

        var response = salesOrderService.approve(HQ, FINISHING_EMPLOYEE, "HQ_MANAGER", soNumber);
        assertThat(response.status()).isEqualTo("APPROVED");
        assertThat(response.approvedBy()).isEqualTo(FINISHING_EMPLOYEE);
        verify(stockClient).reserve(any(), eq(FIRST_EMPLOYEE));
        verify(stockClient, never()).reserve(any(), eq(FINISHING_EMPLOYEE));
        assertThat(events.stream(SalesOrderApprovedEvent.class).map(SalesOrderApprovedEvent::approvedBy))
                .containsExactly(FINISHING_EMPLOYEE);
        assertThatThrownBy(() -> salesOrderService.approve(HQ, FIRST_EMPLOYEE, "HQ_MANAGER", soNumber))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.INVALID_STATUS_TRANSITION));
        assertThat(approvedActivityEmployees()).containsExactly(FINISHING_EMPLOYEE);
    }

    @Test
    @DisplayName("예약 반영이 확인되지 않은 재시도에서는 최초 요청자 사번으로 재전송한다")
    void approve_unconfirmedReservation_retriesAsFirstEmployee() {
        String soNumber = order.getSoNumber();
        doThrow(new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE))
                .doNothing().when(stockClient).reserve(any(), eq(FIRST_EMPLOYEE));

        assertThatThrownBy(() -> salesOrderService.approve(HQ, FIRST_EMPLOYEE, "HQ_MANAGER", soNumber))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
        assertApprovalInProgressBlocksStatusChanges();

        var response = salesOrderService.approve(HQ, FINISHING_EMPLOYEE, "HQ_MANAGER", soNumber);
        assertThat(response.approvedBy()).isEqualTo(FINISHING_EMPLOYEE);
        verify(stockClient, times(2)).reserve(any(), eq(FIRST_EMPLOYEE));
    }

    @Test
    @DisplayName("첫 예약이 재고 부족으로 확정 거절되면 발주를 취소할 수 있다")
    void approve_insufficientStock_clearsPendingAttempt() {
        String soNumber = order.getSoNumber();
        doThrow(new BusinessException(SalesOrderErrorCode.INSUFFICIENT_STOCK))
                .when(stockClient).reserve(any(), eq(FIRST_EMPLOYEE));

        assertThatThrownBy(() -> salesOrderService.approve(HQ, FIRST_EMPLOYEE, "HQ_MANAGER", soNumber))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.INSUFFICIENT_STOCK));
        assertThat(salesOrderService.cancel(HQ, FIRST_EMPLOYEE, "HQ_MANAGER", soNumber,
                new SalesOrderCancelRequest("발주 취소")).status()).isEqualTo("CANCELED");
        verify(stockClient, never()).release(any(), anyString());
        assertThat(approvedActivityEmployees()).isEmpty();
    }

    @Test
    @DisplayName("승인 발주의 예약 해제 실패는 이력을 남기지 않고 재시도 성공 시 취소자 이력을 한 건 저장한다")
    void cancel_approvedOrder_recordsActivityOnlyAfterReservationReleaseSucceeds() {
        String soNumber = order.getSoNumber();
        order.approve(FIRST_EMPLOYEE, LocalDate.now(clock));
        salesOrderRepository.saveAndFlush(order);
        var request = new SalesOrderCancelRequest("예약 해제 재시도");
        doThrow(new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE))
                .doNothing().when(stockClient).release(any(SalesOrder.class), eq(FINISHING_EMPLOYEE));

        assertThatThrownBy(() -> salesOrderService.cancel(HQ, FINISHING_EMPLOYEE, "HQ_MANAGER", soNumber, request))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
        assertThat(salesOrderRepository.findBySoNumber(soNumber).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.APPROVED);
        assertThat(activityEmployees(SalesOrderStatus.CANCELED)).isEmpty();

        var response = salesOrderService.cancel(HQ, FINISHING_EMPLOYEE, "HQ_MANAGER", soNumber, request);
        assertThat(response.status()).isEqualTo("CANCELED");
        assertThat(salesOrderRepository.findBySoNumber(soNumber).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.CANCELED);
        assertThat(activityEmployees(SalesOrderStatus.CANCELED)).containsExactly(FINISHING_EMPLOYEE);
    }

    @Test
    @DisplayName("첫 예약이 거절되어도 재시도가 진행 중이면 취소와 거절을 차단한다")
    void approve_firstFailureDoesNotClearConcurrentRetry() throws Exception {
        String soNumber = order.getSoNumber();
        var firstStarted = new CountDownLatch(1);
        var retryStarted = new CountDownLatch(1);
        var finishRetry = new CountDownLatch(1);
        doAnswer(invocation -> {
            firstStarted.countDown();
            assertThat(retryStarted.await(10, TimeUnit.SECONDS)).isTrue();
            throw new BusinessException(SalesOrderErrorCode.INSUFFICIENT_STOCK);
        }).doAnswer(invocation -> {
            retryStarted.countDown();
            assertThat(finishRetry.await(10, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(stockClient).reserve(any(), eq(FIRST_EMPLOYEE));

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                assertThatThrownBy(() -> salesOrderService.approve(HQ, FIRST_EMPLOYEE, "HQ_MANAGER", soNumber))
                        .isInstanceOfSatisfying(BusinessException.class,
                                e -> assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.INSUFFICIENT_STOCK));
            });
            assertThat(firstStarted.await(5, TimeUnit.SECONDS)).isTrue();
            var retry = executor.submit(() -> salesOrderService.approve(HQ, FINISHING_EMPLOYEE, "HQ_MANAGER", soNumber));
            try {
                first.get(5, TimeUnit.SECONDS);
                assertApprovalInProgressBlocksStatusChanges();
            } finally {
                finishRetry.countDown();
            }
            assertThat(retry.get(5, TimeUnit.SECONDS).approvedBy()).isEqualTo(FINISHING_EMPLOYEE);
        }
    }

    private void assertApprovalInProgressBlocksStatusChanges() {
        String soNumber = order.getSoNumber();
        assertThatThrownBy(() -> salesOrderService.cancel(HQ, FIRST_EMPLOYEE, "HQ_MANAGER", soNumber,
                new SalesOrderCancelRequest("발주 취소")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.STOCK_COMMAND_BUSY));
        assertThatThrownBy(() -> salesOrderService.reject(HQ, FIRST_EMPLOYEE, "HQ_MANAGER", soNumber,
                new SalesOrderRejectRequest(RejectReason.OTHER, "발주 거절")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.STOCK_COMMAND_BUSY));
    }

    private List<String> approvedActivityEmployees() {
        return activityEmployees(SalesOrderStatus.APPROVED);
    }

    private List<String> activityEmployees(SalesOrderStatus action) {
        return jdbcClient.sql("""
                SELECT employee_number
                FROM sales_order_activities
                WHERE order_number = :orderNumber AND action = :action
                """)
                .param("orderNumber", order.getSoNumber())
                .param("action", action.name())
                .query(String.class)
                .list();
    }

    private void assertNoSalesTransaction() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                .as("Inventory 호출 시 Sales DB 트랜잭션")
                .isFalse();
    }
}
