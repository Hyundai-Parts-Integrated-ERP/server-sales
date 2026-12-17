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
public class SalesOrderShippedNotifier {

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
}
