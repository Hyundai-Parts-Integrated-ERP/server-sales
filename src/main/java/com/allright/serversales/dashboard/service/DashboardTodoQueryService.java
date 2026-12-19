package com.allright.serversales.dashboard.service;

import com.allright.serversales.dashboard.dto.DashboardTodoType;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderLine;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class DashboardTodoQueryService {

    private final SalesOrderRepository salesOrderRepository;

    @Transactional(readOnly = true)
    public TodoOrders findOrders(DashboardTodoType type, LocalDate today) {
        boolean withApproval = type == null || type == DashboardTodoType.APPROVAL_PENDING;
        boolean withReceipt = type == null || type == DashboardTodoType.RECEIPT_PENDING;
        boolean withDelayed = type == null || type == DashboardTodoType.DELAYED;

        List<SalesOrder> requested = withApproval
                ? salesOrderRepository.findTop7ByStatusOrderByRequestedAtDescIdDesc(SalesOrderStatus.REQUESTED)
                : List.of();
        List<SalesOrder> approved = withReceipt
                ? salesOrderRepository.findTop7ByStatusOrderByApprovedAtDescIdDesc(SalesOrderStatus.APPROVED)
                : List.of();
        List<SalesOrder> delayed = withDelayed
                ? salesOrderRepository.findTop7ByStatusAndDesiredDateBeforeOrderByDesiredDateAscIdDesc(
                        SalesOrderStatus.APPROVED, today)
                : List.of();

        List<String> branchCodes = Stream.of(requested, approved, delayed)
                .flatMap(List::stream)
                .map(SalesOrder::getToWarehouseCode)
                .distinct()
                .toList();

        // 요청하지 않은 탭은 조회 결과가 없는 탭과 구분하도록 null을 반환함
        return new TodoOrders(
                withApproval ? requested.stream().map(order -> summarize(order, order.getRequestedAt())).toList() : null,
                withReceipt ? approved.stream().map(order -> summarize(order, order.getApprovedAt())).toList() : null,
                withDelayed ? delayed.stream()
                        .map(order -> new DelayedOrder(order.getSoNumber(), order.getToWarehouseCode(), order.getDesiredDate()))
                        .toList() : null,
                branchCodes);
    }

    private PendingOrder summarize(SalesOrder order, LocalDate date) {
        List<SalesOrderLine> lines = order.getLines();
        String firstName = lines.getFirst().getNameSnapshot();
        String summary = lines.size() > 1 ? firstName + " 외 " + (lines.size() - 1) + "건" : firstName;
        return new PendingOrder(order.getSoNumber(), order.getToWarehouseCode(), summary, date);
    }

    public record TodoOrders(
            List<PendingOrder> approvalPending,
            List<PendingOrder> receiptPending,
            List<DelayedOrder> delayed,
            List<String> branchCodes
    ) {
    }

    public record PendingOrder(String soNumber, String branchCode, String summary, LocalDate date) {
    }

    public record DelayedOrder(String soNumber, String branchCode, LocalDate desiredDate) {
    }
}
