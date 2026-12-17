package com.allright.serversales.salesorder.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "sales_order_lines")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrderLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_id")
    private SalesOrder salesOrder;

    @Column(nullable = false)
    private int lineNo;

    @Column(nullable = false, length = 50)
    private String sku;

    @Column(nullable = false, length = 100)
    private String nameSnapshot;

    @Column(nullable = false)
    private long unitPriceSnapshot;

    @Column(nullable = false)
    private int quantity;

    // V11 이전 발주는 단위를 저장하지 않아 null
    @Column(length = 20)
    private String unitSnapshot;

    // 도착 확인 전에는 null
    private Integer receivedQuantity;

    static SalesOrderLine of(SalesOrder salesOrder, int lineNo, String sku, String nameSnapshot,
                             String unitSnapshot, long unitPriceSnapshot, int quantity) {
        SalesOrderLine line = new SalesOrderLine();
        line.salesOrder = salesOrder;
        line.lineNo = lineNo;
        line.sku = sku;
        line.nameSnapshot = nameSnapshot;
        line.unitSnapshot = unitSnapshot;
        line.unitPriceSnapshot = unitPriceSnapshot;
        line.quantity = quantity;
        return line;
    }

    void receive(int receivedQuantity) {
        this.receivedQuantity = receivedQuantity;
    }

    long amount() {
        return unitPriceSnapshot * quantity;
    }
}