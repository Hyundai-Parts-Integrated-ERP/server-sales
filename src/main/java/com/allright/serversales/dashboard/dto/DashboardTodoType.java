package com.allright.serversales.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "할 일 탭 종류(APPROVAL_PENDING, RECEIPT_PENDING, DELAYED)")
public enum DashboardTodoType {
    APPROVAL_PENDING,
    RECEIPT_PENDING,
    DELAYED
}
