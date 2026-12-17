package com.allright.serversales.salesorder.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Formula;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "sales_orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String soNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SalesOrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private SalesOrderPriority priority;

    @Column(nullable = false)
    private LocalDate desiredDate;

    @Column(nullable = false, length = 30)
    private String requestedBy;

    @Column(nullable = false, length = 30)
    private String fromWarehouseCode;

    @Column(nullable = false, length = 30)
    private String toWarehouseCode;

    @Column(nullable = false)
    private LocalDate requestedAt;

    @Column(nullable = false)
    private long totalAmount;

    @Column(length = 200)
    private String note;

    @Column(nullable = false, length = 100)
    private String idempotencyKey;

    @Column(nullable = false, length = 64)
    private String requestHash;

    // 저장 시 version이 달라졌으면 JPA가 예외를 던짐. 동시 승인에서 나중에 저장하는 쪽이 실패함
    @Version
    private long version;

    // 승인 전에는 값이 없으므로 nullable
    @Column(length = 30)
    private String approvedBy;

    private LocalDate approvedAt;

    // 거절 전에는 값이 없으므로 nullable
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private RejectReason rejectReasonCode;

    @Column(length = 200)
    private String rejectMemo;

    @Column(length = 500)
    private String cancelReason;

    // 도착 확인 전에는 값이 없으므로 nullable. 대시보드가 기간별 입고 건수를 셀 때 기준이 됨
    private LocalDate receivedAt;

    @OneToMany(mappedBy = "salesOrder", cascade = CascadeType.ALL)
    @OrderBy("lineNo ASC")
    private List<SalesOrderLine> lines = new ArrayList<>();

    @Formula("(select count(*) from sales_order_lines l where l.sales_order_id = id)")
    private int lineCount;

    @Formula("(select coalesce(sum(l.quantity), 0) from sales_order_lines l where l.sales_order_id = id)")
    private long totalQuantity;

    // 목록에서 라인을 하나씩 불러오면 발주마다 쿼리가 늘어나므로(N+1), lineCount처럼 목록 조회 한 번에 함께 읽음
    @Formula("(select l.name_snapshot from sales_order_lines l where l.sales_order_id = id and l.line_no = 1)")
    private String firstItemName;

    public static SalesOrder request(String soNumber, String fromWarehouseCode,
                                     String toWarehouseCode, LocalDate requestedAt, SalesOrderPriority priority,
                                     LocalDate desiredDate, String requestedBy, String note, String idempotencyKey, String requestHash) {
        SalesOrder order = new SalesOrder();
        order.soNumber = soNumber;
        order.status = SalesOrderStatus.REQUESTED;
        order.fromWarehouseCode = fromWarehouseCode;
        order.toWarehouseCode = toWarehouseCode;
        order.requestedAt = requestedAt;
        order.priority = priority;
        order.desiredDate = desiredDate;
        order.requestedBy = requestedBy;
        order.totalAmount = 0L;
        order.note = note;
        order.idempotencyKey = idempotencyKey;
        order.requestHash = requestHash;
        return order;
    }

    public void addLine(String sku, String nameSnapshot, long unitPriceSnapshot, int quantity) {
        SalesOrderLine line = SalesOrderLine.of(this, lines.size() + 1, sku, nameSnapshot,
                unitPriceSnapshot, quantity);
        lines.add(line);
        totalAmount += line.amount();
    }

    public boolean hasSameRequest(String requestHash) {
        return this.requestHash.equals(requestHash);
    }

    public boolean isRequested() {
        return status == SalesOrderStatus.REQUESTED;
    }

    public void approve(String approvedBy, LocalDate approvedAt) {
        this.status = SalesOrderStatus.APPROVED;
        this.approvedBy = approvedBy;
        this.approvedAt = approvedAt;
    }

    public void reject(RejectReason reasonCode, String memo) {
        this.status = SalesOrderStatus.REJECTED;
        this.rejectReasonCode = reasonCode;
        this.rejectMemo = memo;
    }

    public void cancel(String reason) {
        this.status = SalesOrderStatus.CANCELED;
        this.cancelReason = reason;
    }

    // 도착 확인으로 발주를 닫음. 재고 이동은 서비스가 먼저 끝낸 뒤에 호출함
    public void receive(LocalDate receivedAt) {
        this.status = SalesOrderStatus.RECEIVED;
        this.receivedAt = receivedAt;
    }

    // 도착 희망일이 지났는데 아직 도착 확인 전(APPROVED)이면 지연
    public boolean isDelayed(LocalDate today) {
        return status == SalesOrderStatus.APPROVED && desiredDate.isBefore(today);
    }
}