package com.allright.serversales.notification.client;

import java.util.List;

// Notification POST /internal/notifications 요청 본문
public record NotificationRequest(
        String type,
        String priority,
        Recipients recipients,
        String title,
        String body,
        String sourceType,
        String sourceNo,
        List<String> channels,
        String eventId
) {

    // roles로 조회한 활성 사용자 중 tenancyCode 소속만 받음
    public record Recipients(List<String> roles, String tenancyCode) {
    }
}
