package com.allright.serversales.salesorder.client;

// Item lookup 응답 중 발주에 쓰는 필드. 나머지 필드는 무시함
public record ItemInfo(String sku, String name, String unit, long unitPrice, boolean active) {
}
