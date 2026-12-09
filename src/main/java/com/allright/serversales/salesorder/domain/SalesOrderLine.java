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

    static SalesOrderLine of(SalesOrder salesOrder, int lineNo, String sku,
                             String nameSnapshot, long unitPriceSnapshot, int quantity) {
        SalesOrderLine line = new SalesOrderLine();
        line.salesOrder = salesOrder;
        line.lineNo = lineNo;
        line.sku = sku;
        line.nameSnapshot = nameSnapshot;
        line.unitPriceSnapshot = unitPriceSnapshot;
        line.quantity = quantity;
        return line;
    }

    long amount() {
        return unitPriceSnapshot * quantity;
    }
}