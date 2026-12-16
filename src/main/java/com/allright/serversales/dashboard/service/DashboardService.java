package com.allright.serversales.dashboard.service;

import com.allright.serversales.dashboard.client.InventoryMovementClient;
import com.allright.serversales.dashboard.client.InventorySummaryClient;
import com.allright.serversales.dashboard.client.ProcurementStatusClient;
import com.allright.serversales.dashboard.client.ProcurementSummaryClient;
import com.allright.serversales.dashboard.client.ProcurementTodoClient;
import com.allright.serversales.dashboard.client.WarehouseNameClient;
import com.allright.serversales.dashboard.dto.BranchDashboardResponse;
import com.allright.serversales.dashboard.dto.DashboardChartsResponse;
import com.allright.serversales.dashboard.dto.DashboardSummaryResponse;
import com.allright.serversales.dashboard.dto.DashboardTodoType;
import com.allright.serversales.dashboard.dto.DashboardTodosResponse;
import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.global.exception.ErrorResponse;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderLine;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderKpiResponse;
import com.allright.serversales.salesorder.dto.SalesOrderReceivedSummary;
import com.allright.serversales.salesorder.dto.SalesOrderStatusCount;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import com.allright.serversales.salesorder.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int MIN_CHART_DAYS = 1;
    private static final int MAX_CHART_DAYS = 30;
    // Procurement의 enum을 가져오지 않고, 차트에 나오는 순서를 여기서 고정함
    private static final List<String> PURCHASE_ORDER_STATUSES =
            List.of("DRAFT", "CONFIRMED", "RECEIVED", "CANCELED");

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderService salesOrderService;
    private final WarehouseNameClient warehouseNameClient;
    private final ProcurementTodoClient procurementTodoClient;
    private final InventoryMovementClient inventoryMovementClient;
    private final ProcurementStatusClient procurementStatusClient;
    private final InventorySummaryClient inventorySummaryClient;
    private final ProcurementSummaryClient procurementSummaryClient;
    private final Clock clock;

    public DashboardSummaryResponse getSummary(Tenancy tenancy, String role) {
        // 대시보드는 본사 화면이라, 집계를 시작하기 전에 지점을 먼저 막음
        if (!tenancy.isHq()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }

        // 본사 소속이면 getKpi가 전체 지점을 집계하므로 별도 집계 쿼리를 만들지 않음
        SalesOrderKpiResponse kpi = salesOrderService.getKpi(tenancy);
        // 실패한 서비스 이름을 모아 응답에 알려주고, 나머지 값은 그대로 내려줌
        List<String> unavailableServices = new ArrayList<>();
        DashboardSummaryResponse.Inventory inventory =
                fetch("inventory", inventorySummaryClient::getSummary, unavailableServices);
        DashboardSummaryResponse.Procurement procurement =
                fetch("procurement", () -> procurementSummaryClient.getSummary(role), unavailableServices);

        return new DashboardSummaryResponse(
                inventory,
                procurement,
                new DashboardSummaryResponse.Sales(kpi.requestedCount(), kpi.approvedCount()),
                OffsetDateTime.now(clock),
                unavailableServices);
    }

    // 발주 라인은 지연 로딩이라, 요약 문구를 만드는 동안 트랜잭션을 유지함
    @Transactional(readOnly = true)
    public DashboardTodosResponse getTodos(Tenancy tenancy, String role, DashboardTodoType type) {
        if (!tenancy.isHq()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }

        // type이 없으면 3탭 전부, 있으면 그 탭만 계산해 불필요한 DB·외부 호출을 줄임
        boolean withApproval = type == null || type == DashboardTodoType.APPROVAL_PENDING;
        boolean withReceipt = type == null || type == DashboardTodoType.RECEIPT_PENDING;
        boolean withDelayed = type == null || type == DashboardTodoType.DELAYED;

        LocalDate today = LocalDate.now(clock);
        List<SalesOrder> requested = withApproval
                ? salesOrderRepository.findTop7ByStatusOrderByRequestedAtDescIdDesc(SalesOrderStatus.REQUESTED)
                : List.of();
        List<SalesOrder> approved = withReceipt
                ? salesOrderRepository.findTop7ByStatusOrderByApprovedAtDescIdDesc(SalesOrderStatus.APPROVED)
                : List.of();
        // 합친 뒤 7건으로 자르므로 발주 쪽도 7건이면 충분함
        List<SalesOrder> delayedOrders = withDelayed
                ? salesOrderRepository.findTop7ByStatusAndDesiredDateBeforeOrderByDesiredDateAscIdDesc(
                        SalesOrderStatus.APPROVED, today)
                : List.of();

        List<String> unavailableServices = new ArrayList<>();
        Map<String, String> branchNames = new HashMap<>();
        // 같은 지점이 여러 건이어도 코드마다 한 번만 물어 호출 수를 줄임
        List<String> codes = Stream.of(requested, approved, delayedOrders)
                .flatMap(List::stream)
                .map(SalesOrder::getToWarehouseCode)
                .distinct()
                .toList();
        for (String code : codes) {
            // Inventory가 죽었으면 코드마다 타임아웃을 기다리지 않도록 첫 실패에서 멈춤
            if (unavailableServices.contains("inventory")) {
                break;
            }
            try {
                branchNames.put(code, warehouseNameClient.getName(code));
            } catch (RestClientException e) {
                log.warn("대시보드 지점명 조회 실패", e);
                unavailableServices.add("inventory");
            }
        }

        // 요청하지 않은 탭은 빈 목록과 구분되도록 null로 둠
        List<DashboardTodosResponse.SalesOrderTodo> approvalPending = withApproval
                ? requested.stream()
                        .map(order -> toTodo(order, order.getRequestedAt(), branchNames))
                        .toList()
                : null;
        List<DashboardTodosResponse.SalesOrderTodo> receiptPending = withReceipt
                ? approved.stream()
                        .map(order -> toTodo(order, order.getApprovedAt(), branchNames))
                        .toList()
                : null;

        List<DashboardTodosResponse.DelayedTodo> delayed = null;
        if (withDelayed) {
            List<DashboardTodosResponse.DelayedTodo> delayedSalesOrders = delayedOrders.stream()
                    .map(order -> new DashboardTodosResponse.DelayedTodo(
                            DashboardTodosResponse.DelayedType.SALES_ORDER,
                            order.getSoNumber(),
                            branchNames.get(order.getToWarehouseCode()),
                            ChronoUnit.DAYS.between(order.getDesiredDate(), today)))
                    .toList();

            // 오늘 포함 365일은 Procurement가 허용하는 최대 조회 기간임
            List<ProcurementTodoClient.PurchaseOrderItem> confirmedOrders = fetch("procurement",
                    () -> procurementTodoClient.findConfirmedOrders(role, today.minusDays(364), today),
                    unavailableServices);
            // 조회에 실패했으면 구매 주문 지연만 비우고 발주 지연은 그대로 내려줌
            List<DashboardTodosResponse.DelayedTodo> delayedPurchaseOrders = confirmedOrders == null
                    ? List.of()
                    : confirmedOrders.stream()
                            // 예정일이 오늘이면 아직 지연이 아님
                            .filter(po -> po.expectedDate() != null && po.expectedDate().isBefore(today))
                            .map(po -> new DashboardTodosResponse.DelayedTodo(
                                    DashboardTodosResponse.DelayedType.PURCHASE_ORDER,
                                    po.poNumber(),
                                    po.vendorName(),
                                    ChronoUnit.DAYS.between(po.expectedDate(), today)))
                            .toList();

            // 두 목록을 합친 뒤에야 전체 기준 상위 7건을 알 수 있어서 합친 다음에 자름
            delayed = Stream.concat(delayedSalesOrders.stream(), delayedPurchaseOrders.stream())
                    .sorted(Comparator.comparingLong(DashboardTodosResponse.DelayedTodo::delayDays).reversed())
                    .limit(7)
                    .toList();
        }

        return new DashboardTodosResponse(approvalPending, receiptPending, delayed, unavailableServices);
    }

    public BranchDashboardResponse getBranchSummary(Tenancy tenancy, LocalDate from, LocalDate to) {
        // 지점 담당자 화면이라 본사는 막음. 집계 전에 먼저 거절
        if (!tenancy.isBranch()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }

        // 기간을 생략하면 이번 달 1일부터 오늘까지로 봄
        LocalDate today = LocalDate.now(clock);
        LocalDate periodTo = to != null ? to : today;
        LocalDate periodFrom = from != null ? from : today.withDayOfMonth(1);
        // 기본 값을 채운 뒤 비교해야 to만 과거로 보낸 경우도 걸러짐
        if (periodFrom.isAfter(periodTo)) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation("from", "to보다 늦을 수 없습니다.")));
        }

        // 지점이면 getKpi가 자기 지점만 집계함. 입고 대기는 기간과 무관한 현재 건수라 기간을 넘기지 않음
        long awaitingReceiptCount = salesOrderService.getKpi(tenancy).approvedCount();

        // 지점 코드는 헤더에서 온 값이라 다른 지점을 조회할 수 없음
        SalesOrderReceivedSummary received = salesOrderRepository.sumReceived(
                tenancy.code(), periodFrom, periodTo);

        // Inventory가 죽어도 발주 값은 Sales 자체 데이터라 재고 필드만 null로 두고 200을 줌
        List<String> unavailableServices = new ArrayList<>();
        DashboardSummaryResponse.Inventory inventory = fetch("inventory",
                () -> inventorySummaryClient.getSummary(tenancy.code()), unavailableServices);

        return new BranchDashboardResponse(
                inventory != null ? Long.valueOf(inventory.lowStockCount()) : null,
                inventory != null ? Long.valueOf(inventory.outOfStockCount()) : null,
                awaitingReceiptCount,
                received.orderCount(), received.supplyAmount(),
                OffsetDateTime.now(clock), unavailableServices);
    }

    public DashboardChartsResponse getCharts(Tenancy tenancy, String role, int days) {
        if (!tenancy.isHq()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }
        // 하루마다 Inventory를 두 번 호출하므로 호출 수가 무한히 늘지 않게 최대 30일로 제한함
        if (days < MIN_CHART_DAYS || days > MAX_CHART_DAYS) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation("days", "1 이상 30 이하여야 합니다.")));
        }

        // 오늘을 포함해 days일이라 시작일은 days - 1일 전임
        LocalDate today = LocalDate.now(clock);
        LocalDate from = today.minusDays(days - 1L);

        // 건수가 없는 상태도 차트에 0으로 나오도록 먼저 모두 0으로 채우고, 조회된 값으로 덮음
        Map<SalesOrderStatus, Long> salesOrderStatus = new EnumMap<>(SalesOrderStatus.class);
        for (SalesOrderStatus status : SalesOrderStatus.values()) {
            salesOrderStatus.put(status, 0L);
        }
        for (SalesOrderStatusCount count : salesOrderRepository.countByStatus(from, today)) {
            salesOrderStatus.put(count.status(), count.count());
        }

        // 실패한 서비스 이름을 모아 응답에 알려주고, Sales 자체 집계는 그대로 내려줌
        List<String> unavailableServices = new ArrayList<>();
        // 하루라도 실패하면 일부 날짜만 보이는 차트가 되므로 전체를 실패로 보고 null로 둠
        List<DashboardChartsResponse.DailyMovement> dailyMovements = fetch("inventory", () -> {
            List<DashboardChartsResponse.DailyMovement> result = new ArrayList<>();
            // 차트가 왼쪽에서 오른쪽으로 시간 순서대로 그려지도록 오래된 날부터 담음
            for (LocalDate date = from; !date.isAfter(today); date = date.plusDays(1)) {
                result.add(new DashboardChartsResponse.DailyMovement(
                        date,
                        inventoryMovementClient.countInbound(date),
                        inventoryMovementClient.countOutbound(date)));
            }
            return result;
        }, unavailableServices);

        // 상태 하나라도 실패하면 일부 상태만 보이는 차트가 되므로 전체를 실패로 보고 null로 둠
        Map<String, Long> purchaseOrderStatus = fetch("procurement", () -> {
            Map<String, Long> result = new LinkedHashMap<>();
            for (String status : PURCHASE_ORDER_STATUSES) {
                result.put(status, procurementStatusClient.count(role, status, from, today));
            }
            return result;
        }, unavailableServices);

        return new DashboardChartsResponse(dailyMovements, salesOrderStatus, purchaseOrderStatus, unavailableServices);
    }

    // 탭마다 기준 날짜가 달라서(요청일, 승인일) 날짜만 바깥에서 받음
    private DashboardTodosResponse.SalesOrderTodo toTodo(SalesOrder order, LocalDate date,
                                                         Map<String, String> branchNames) {
        List<SalesOrderLine> lines = order.getLines();
        // 한 줄에 맞추려고 첫 품목만 이름으로 보여주고 나머지는 건수로 줄임
        String firstName = lines.get(0).getNameSnapshot();
        String summary = lines.size() > 1
                ? firstName + " 외 " + (lines.size() - 1) + "건"
                : firstName;
        // 조회에 실패했거나 건너뛴 코드는 맵에 없어 null이 됨
        return new DashboardTodosResponse.SalesOrderTodo(
                order.getSoNumber(), order.getToWarehouseCode(),
                branchNames.get(order.getToWarehouseCode()), summary, date);
    }

    // 한 서비스가 죽어도 대시보드 전체가 막히지 않도록 실패를 null과 이름으로 바꿈
    private <T> T fetch(String serviceName, Supplier<T> call, List<String> unavailableServices) {
        try {
            T result = call.get();
            // 본문이 비어 있으면 값을 알 수 없으므로 실패와 같게 다룸
            if (result != null) {
                return result;
            }
        } catch (RestClientException e) {
            // 장애 원인은 응답에 싣지 않고 로그로만 남김
            log.warn("대시보드 {} 조회 실패", serviceName, e);
        }
        unavailableServices.add(serviceName);
        return null;
    }
}