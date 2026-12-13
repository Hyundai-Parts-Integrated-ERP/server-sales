package com.allright.serversales.salesorder.client;

// (가용 = 현재고 - 예약)은 Inventory가 계산해 주므로 Sales에서 다시 계산하지 않음
public record StockAvailability(String sku, int currentQuantity, int reservedQuantity,
                                int availableQuantity) {
}
