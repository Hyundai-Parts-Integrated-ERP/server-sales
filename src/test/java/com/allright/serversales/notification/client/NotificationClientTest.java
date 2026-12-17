package com.allright.serversales.notification.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class NotificationClientTest {

    static final String URL = "http://notification/internal/notifications";

    MockRestServiceServer server;
    NotificationClient client;

    final NotificationRequest request = new NotificationRequest(
            "SO_SHIPPED", "NORMAL",
            new NotificationRequest.Recipients(List.of("BRANCH_MANAGER", "BRANCH_STAFF"), "WH-BR-001"),
            "발주 출고", "SO-2026-0012이 출고되었습니다. 도착 시 입고를 확인해 주세요.",
            "SALES_ORDER", "SO-2026-0012", List.of("INAPP"), "sales:so-shipped:SO-2026-0012");

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://notification");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new NotificationClient(builder.build());
    }

    @Test
    @DisplayName("사번, 추적 ID 헤더와 함께 알림 본문을 보낸다")
    void publish_sendsHeadersAndBody() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(NotificationClient.USER_ID, "HQ002"))
                .andExpect(header(NotificationClient.TRACE_ID, "trace-1"))
                .andExpect(jsonPath("$.type").value("SO_SHIPPED"))
                .andExpect(jsonPath("$.recipients.tenancyCode").value("WH-BR-001"))
                .andExpect(jsonPath("$.sourceType").value("SALES_ORDER"))
                .andExpect(jsonPath("$.eventId").value("sales:so-shipped:SO-2026-0012"))
                .andRespond(withStatus(HttpStatus.ACCEPTED));

        client.publish(request, "HQ002", "trace-1");

        server.verify();
    }

    @Test
    @DisplayName("Notification이 실패로 응답하면 예외를 던진다")
    void publish_upstreamError() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.publish(request, "HQ002", "trace-1"))
                .isInstanceOf(RestClientException.class);
    }
}
