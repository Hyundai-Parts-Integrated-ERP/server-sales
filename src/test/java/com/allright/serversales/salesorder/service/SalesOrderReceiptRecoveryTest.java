package com.allright.serversales.salesorder.service;

import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.salesorder.client.StockClient;
import com.allright.serversales.salesorder.domain.DiscrepancyReason;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.request.SalesOrderCancelRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderReceiveRequest;
import com.allright.serversales.salesorder.dto.response.SalesOrderResponse;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest
class SalesOrderReceiptRecoveryTest {

    private static final String WAREHOUSE = "WH-BR-TEST";
    private static final String FIRST_EMPLOYEE = "BR001";
    private static final String RETRY_EMPLOYEE = "BR002";
    private static final Tenancy BRANCH = new Tenancy("BRANCH", WAREHOUSE);
    private static final Tenancy HQ = new Tenancy("HQ", "HQ");
    private static final List<StockClient.StockLine> ONE_UNIT = List.of(new StockClient.StockLine("SKU-1", 1));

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

    private SalesOrder order;

    @BeforeEach
    void saveApprovedOrder() {
        String suffix = UUID.randomUUID().toString().substring(0, 12);
        LocalDate today = LocalDate.now(clock);
        order = SalesOrder.request("SO-TEST-" + suffix, "WH-HQ-001", WAREHOUSE, today,
                SalesOrderPriority.NORMAL, today, FIRST_EMPLOYEE, null, "receipt-" + suffix, "hash");
        order.addLine("SKU-1", "부품", 100L, 2);
        order.approve("HQ001", today);
        order = salesOrderRepository.saveAndFlush(order);
    }

    @AfterEach
    void deleteFixture() {
        if (order != null && order.getId() != null) {
            jdbcClient.sql("DELETE FROM sales_order_activities WHERE order_number = :number")
                    .param("number", order.getSoNumber())
                    .update();
            salesOrderRepository.deleteById(order.getId());
        }
    }

    @Test
    @DisplayName("출고 뒤 입고가 실패하면 본사 취소와 다른 내용은 거절하고 다른 담당자의 동일 재시도를 허용한다")
    void resumeWithOriginalInventoryCommandsAfterRollback() {
        String soNumber = order.getSoNumber();
        SalesOrderReceiveRequest request = partialReceipt(1);
        doThrow(new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE))
                .doNothing().when(stockClient).increase(any(), eq(WAREHOUSE), eq(ONE_UNIT), eq(FIRST_EMPLOYEE));

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, FIRST_EMPLOYEE, soNumber, request))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
        assertThat(salesOrderRepository.findBySoNumber(soNumber).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.APPROVED);
        assertThat(receiptActivityEmployees()).isEmpty();

        assertCancellationBlocked();
        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, RETRY_EMPLOYEE, soNumber, partialReceipt(0)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.STOCK_COMMAND_BUSY));

        SalesOrderResponse result = salesOrderService.receive(BRANCH, RETRY_EMPLOYEE, soNumber, request);

        assertThat(result.status()).isEqualTo("RECEIVED");
        assertThat(result.receivedBy()).isEqualTo(RETRY_EMPLOYEE);
        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, FIRST_EMPLOYEE, soNumber, request))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.ALREADY_RECEIVED));
        assertThat(receiptActivityEmployees()).containsExactly(RETRY_EMPLOYEE);
        verify(stockClient, times(2)).shipReserved(any(), eq(ONE_UNIT), eq(FIRST_EMPLOYEE));
        verify(stockClient, times(2)).releaseRemaining(any(), eq(ONE_UNIT), eq(FIRST_EMPLOYEE));
        verify(stockClient, times(2)).increase(any(), eq(WAREHOUSE), eq(ONE_UNIT), eq(FIRST_EMPLOYEE));
    }

    @Test
    @DisplayName("미수령분 해제가 실패하면 지점 입고를 호출하지 않고 같은 담당자의 재시도로 완료한다")
    void resumeAfterReleaseFailure() {
        String soNumber = order.getSoNumber();
        SalesOrderReceiveRequest request = partialReceipt(1);
        doThrow(new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE))
                .doNothing().when(stockClient).releaseRemaining(any(), eq(ONE_UNIT), eq(FIRST_EMPLOYEE));

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, FIRST_EMPLOYEE, soNumber, request))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
        verify(stockClient, never()).increase(any(), anyString(), any(), anyString());
        assertThat(receiptActivityEmployees()).isEmpty();

        assertThat(salesOrderService.receive(BRANCH, FIRST_EMPLOYEE, soNumber, request).status())
                .isEqualTo("RECEIVED");
        verify(stockClient).increase(any(), eq(WAREHOUSE), eq(ONE_UNIT), eq(FIRST_EMPLOYEE));
        assertThat(receiptActivityEmployees()).containsExactly(FIRST_EMPLOYEE);
    }

    private List<String> receiptActivityEmployees() {
        return jdbcClient.sql("""
                SELECT employee_number
                FROM sales_order_activities
                WHERE order_number = :number AND action = 'RECEIVED'
                """)
                .param("number", order.getSoNumber())
                .query(String.class)
                .list();
    }

    @Test
    @DisplayName("첫 재고 명령 처리 중에 겹친 본사 취소를 거절한다")
    void cancelBlockedWhileShipmentIsRunning() throws Exception {
        CountDownLatch shipmentStarted = new CountDownLatch(1);
        CountDownLatch finishShipment = new CountDownLatch(1);
        doAnswer(invocation -> {
            shipmentStarted.countDown();
            assertThat(finishShipment.await(10, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(stockClient).shipReserved(any(), eq(ONE_UNIT), eq(FIRST_EMPLOYEE));

        try (var executor = Executors.newSingleThreadExecutor()) {
            var receipt = executor.submit(() ->
                    salesOrderService.receive(BRANCH, FIRST_EMPLOYEE, order.getSoNumber(), partialReceipt(1)));
            try {
                assertThat(shipmentStarted.await(5, TimeUnit.SECONDS)).isTrue();
                assertCancellationBlocked();
            } finally {
                finishShipment.countDown();
            }
            assertThat(receipt.get(5, TimeUnit.SECONDS).status()).isEqualTo("RECEIVED");
        }
    }

    private void assertCancellationBlocked() {
        assertThatThrownBy(() -> salesOrderService.cancel(
                HQ, "HQ001", "HQ_MANAGER", order.getSoNumber(), new SalesOrderCancelRequest("입고 지연")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.STOCK_COMMAND_BUSY));
        verify(stockClient, never()).release(any(), anyString());
    }

    private SalesOrderReceiveRequest partialReceipt(int quantity) {
        return new SalesOrderReceiveRequest(null, null, DiscrepancyReason.MISSING, null,
                List.of(new SalesOrderReceiveRequest.Line(1, quantity)));
    }
}
