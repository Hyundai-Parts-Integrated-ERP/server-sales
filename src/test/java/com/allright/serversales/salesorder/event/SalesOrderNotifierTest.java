package com.allright.serversales.salesorder.event;

import com.allright.serversales.notification.client.NotificationClient;
import com.allright.serversales.notification.client.NotificationRequest;
import com.allright.serversales.salesorder.domain.DiscrepancyReason;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SalesOrderNotifierTest {

    @Mock
    NotificationClient notificationClient;

    @InjectMocks
    SalesOrderNotifier notifier;

    final SalesOrderApprovedEvent event =
            new SalesOrderApprovedEvent("SO-2026-0012", "WH-BR-001", "HQ002", "trace-1");

    @Test
    @DisplayName("승인된 발주의 도착 지점 직원에게 SO_SHIPPED를 보낸다")
    void onApproved_publishesToBranch() {
        notifier.onApproved(event);

        ArgumentCaptor<NotificationRequest> request = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(notificationClient).publish(request.capture(), eq("HQ002"), eq("trace-1"));
        assertThat(request.getValue()).isEqualTo(new NotificationRequest(
                "SO_SHIPPED", "NORMAL",
                new NotificationRequest.Recipients(List.of("BRANCH_MANAGER", "BRANCH_STAFF"), "WH-BR-001"),
                "발주 출고", "SO-2026-0012이 출고되었습니다. 도착 시 입고를 확인해 주세요.",
                "SALES_ORDER", "SO-2026-0012", List.of("INAPP"), "sales:so-shipped:SO-2026-0012"));
    }

    @Test
    @DisplayName("알림 호출이 실패해도 예외를 밖으로 던지지 않는다")
    void onApproved_failureSwallowed() {
        doThrow(new IllegalStateException("Notification 장애"))
                .when(notificationClient).publish(any(), anyString(), anyString());

        assertThatCode(() -> notifier.onApproved(event)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("도착 수량 차이는 본사 관리자에게 SO_RECEIVED_WITH_DISCREPANCY로 보낸다")
    void onReceivedWithDiscrepancy_publishesToHqManager() {
        notifier.onReceivedWithDiscrepancy(new SalesOrderReceivedWithDiscrepancyEvent(
                "SO-2026-0012", "BR003", DiscrepancyReason.DAMAGED, "trace-2"));

        ArgumentCaptor<NotificationRequest> request = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(notificationClient).publish(request.capture(), eq("BR003"), eq("trace-2"));
        assertThat(request.getValue()).isEqualTo(new NotificationRequest(
                "SO_RECEIVED_WITH_DISCREPANCY", "HIGH",
                new NotificationRequest.Recipients(List.of("HQ_MANAGER"), "HQ"),
                "발주 도착 수량 차이", "SO-2026-0012 도착 수량이 승인 수량과 다릅니다. 사유: 파손",
                "SALES_ORDER", "SO-2026-0012", List.of("INAPP"),
                "sales:so-received-with-discrepancy:SO-2026-0012"));
    }
}
