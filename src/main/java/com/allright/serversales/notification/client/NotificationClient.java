package com.allright.serversales.notification.client;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@RequiredArgsConstructor
public class NotificationClient {

    static final String USER_ID = "X-User-Id";
    static final String TRACE_ID = "X-Trace-Id";

    private final RestClient notificationRestClient;

    // userId는 원 요청 사용자 사번, traceId는 원 요청 추적 ID. 2xx가 아니면 RestClientException을 던짐
    public void publish(NotificationRequest request, String userId, String traceId) {
        notificationRestClient.post()
                .uri("/internal/notifications")
                .header(USER_ID, userId)
                .header(TRACE_ID, traceId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .toBodilessEntity();
    }
}
