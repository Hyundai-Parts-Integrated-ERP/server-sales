package com.allright.serversales.salesorder.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

@Entity
@Table(name = "sales_order_activities")
@Getter
@NoArgsConstructor
public class SalesOrderActivity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_number", nullable = false, length = 20)
    private String orderNumber;

    @Column(name = "employee_number", nullable = false, length = 30)
    private String employeeNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SalesOrderStatus action;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    public SalesOrderActivity(String orderNumber, String employeeNumber,
                              SalesOrderStatus action, OffsetDateTime occurredAt) {
        this.orderNumber = orderNumber;
        this.employeeNumber = employeeNumber;
        this.action = action;
        this.occurredAt = occurredAt;
    }
}
