package com.allright.serversales.salesorder.domain;

// 도착 수량이 승인 수량과 다른 이유
public enum DiscrepancyReason {
    MISSING("누락"),
    DAMAGED("파손"),
    OTHER("기타");

    private final String label;

    DiscrepancyReason(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
