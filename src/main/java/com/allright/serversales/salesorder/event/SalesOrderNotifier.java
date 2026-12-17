package com.allright.serversales.salesorder.event;

import com.allright.serversales.notification.client.NotificationClient;
import com.allright.serversales.notification.client.NotificationRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class SalesOrderNotifier {

    private final NotificationClient notificationClient;

    // 승인이 커밋된 뒤에만 알리고, 별도 스레드에서 보내 알림 지연·실패가 승인 응답에 번지지 않게 함
    // Sales에 별도 출고 단계가 없어 승인 시점을 출고로 봄
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApproved(SalesOrderApprovedEvent event) {
        try {
            notificationClient.publish(new NotificationRequest(
                    "SO_SHIPPED",
                    "NORMAL",
                    new NotificationRequest.Recipients(
                            List.of("BRANCH_MANAGER", "BRANCH_STAFF"), event.toWarehouseCode()),
                    "발주 출고",
                    "%s이 출고되었습니다. 도착 시 입고를 확인해 주세요.".formatted(event.soNumber()),
                    "SALES_ORDER",
                    event.soNumber(),
                    List.of("INAPP"),
                    // 발주 하나는 한 번만 승인되므로 발주 번호로 중복을 막음
                    "sales:so-shipped:" + event.soNumber()
            ), event.approvedBy(), event.traceId());
        } catch (RuntimeException e) {
            log.warn("발주 출고 알림 실패 soNumber={} traceId={}", event.soNumber(), event.traceId(), e);
        }
    }

    // 본사가 차이를 확인하고 필요하면 재고 조정으로 정정하도록 알림
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReceivedWithDiscrepancy(SalesOrderReceivedWithDiscrepancyEvent event) {
        try {
            notificationClient.publish(new NotificationRequest(
                    "SO_RECEIVED_WITH_DISCREPANCY",
                    "HIGH",
                    new NotificationRequest.Recipients(List.of("HQ_MANAGER"), "HQ"),
                    "발주 도착 수량 차이",
                    "%s 도착 수량이 승인 수량과 다릅니다. 사유: %s".formatted(event.soNumber(), event.reason().label()),
                    "SALES_ORDER",
                    event.soNumber(),
                    List.of("INAPP"),
                    // 도착 확인은 발주마다 한 번뿐이라 발주 번호로 중복을 막음
                    "sales:so-received-with-discrepancy:" + event.soNumber()
            ), event.receivedBy(), event.traceId());
        } catch (RuntimeException e) {
            log.warn("발주 도착 차이 알림 실패 soNumber={} traceId={}", event.soNumber(), event.traceId(), e);
        }
    }
}
