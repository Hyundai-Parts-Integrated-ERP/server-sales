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
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderKpiResponse;
import com.allright.serversales.salesorder.dto.SalesOrderReceivedSummary;
import com.allright.serversales.salesorder.dto.SalesOrderStatusCount;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import com.allright.serversales.salesorder.service.SalesOrderService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;
import org.springframework.web.client.ResourceAccessException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final Tenancy HQ = new Tenancy("HQ", "HQ");
    private static final Tenancy BRANCH = new Tenancy("BRANCH", "WH-BR-001");
    private static final String HQ_ROLE = "HQ_MANAGER";

    @Mock
    private SalesOrderService salesOrderService;

    @Mock
    private SalesOrderRepository salesOrderRepository;

    @Mock
    private InventorySummaryClient inventorySummaryClient;

    @Mock
    private ProcurementSummaryClient procurementSummaryClient;

    @Mock
    private WarehouseNameClient warehouseNameClient;

    @Mock
    private ProcurementTodoClient procurementTodoClient;

    @Mock
    private InventoryMovementClient inventoryMovementClient;

    @Mock
    private ProcurementStatusClient procurementStatusClient;

    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-12-08T00:00:00Z"),
            ZoneId.of("Asia/Seoul"));

    private DashboardService dashboardService;
    private DashboardCalls calls;
    private final AtomicLong cacheTime = new AtomicLong();

    @BeforeEach
    void setUp() {
        calls = new DashboardCalls();
        var externalAggregates = new DashboardExternalAggregates(calls, inventorySummaryClient,
                procurementSummaryClient, inventoryMovementClient, procurementStatusClient, cacheTime::get);
        dashboardService = new DashboardService(salesOrderRepository, salesOrderService,
                new DashboardTodoQueryService(salesOrderRepository), warehouseNameClient,
                procurementTodoClient, inventorySummaryClient, calls, externalAggregates, clock);
    }

    @AfterEach
    void shutDownCalls() {
        calls.shutdown();
    }

    @Test
    @DisplayName("본사 요약에서 Inventory 응답을 기다리는 동안 Procurement 조회를 시작한다")
    void getSummary_startsIndependentExternalCallsConcurrently() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        var procurementStarted = new CountDownLatch(1);
        when(inventorySummaryClient.getSummary()).thenAnswer(invocation -> {
            assertThat(procurementStarted.await(2, TimeUnit.SECONDS))
                    .as("Inventory 응답 전 Procurement 조회 시작")
                    .isTrue();
            return new DashboardSummaryResponse.Inventory(0, 0, 0, 0);
        });
        when(procurementSummaryClient.getSummary(HQ_ROLE)).thenAnswer(invocation -> {
            procurementStarted.countDown();
            return new DashboardSummaryResponse.Procurement(0, 0);
        });

        assertThat(dashboardService.getSummary(HQ, HQ_ROLE).unavailableServices()).isEmpty();
    }

    @Test
    @DisplayName("본사 KPI는 성공한 외부 집계만 1분 재사용하고 Sales는 다시 집계한다")
    void getSummary_cachesSuccessForOneMinute() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        var inventory = new DashboardSummaryResponse.Inventory(0, 0, 0, 0);
        when(inventorySummaryClient.getSummary()).thenReturn(inventory);
        var procurement = new DashboardSummaryResponse.Procurement(2, 1);
        when(procurementSummaryClient.getSummary(HQ_ROLE))
                .thenThrow(new ResourceAccessException("timeout"))
                .thenReturn(procurement);

        assertThat(dashboardService.getSummary(HQ, HQ_ROLE).unavailableServices()).containsExactly("procurement");
        assertThat(dashboardService.getSummary(HQ, HQ_ROLE).procurement()).isEqualTo(procurement);
        cacheTime.addAndGet(Duration.ofSeconds(59).toNanos());
        assertThat(dashboardService.getSummary(HQ, HQ_ROLE).inventory()).isEqualTo(inventory);
        verify(inventorySummaryClient).getSummary();
        verify(procurementSummaryClient, times(2)).getSummary(HQ_ROLE);

        cacheTime.addAndGet(Duration.ofSeconds(2).toNanos());
        assertThat(dashboardService.getSummary(HQ, HQ_ROLE).unavailableServices()).isEmpty();
        verify(inventorySummaryClient, times(2)).getSummary();
        verify(procurementSummaryClient, times(3)).getSummary(HQ_ROLE);
        verify(salesOrderService, times(4)).getKpi(HQ);
    }

    @Test
    @DisplayName("본사는 전체 지점의 요청 건수와 승인 건수를 받는다")
    void getSummary_hq_returnsSalesKpi() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        // 두 서비스가 정상일 때만 unavailableServices가 비므로 값을 채워 둠
        when(inventorySummaryClient.getSummary())
                .thenReturn(new DashboardSummaryResponse.Inventory(0, 0, 0, 0));
        when(procurementSummaryClient.getSummary(HQ_ROLE))
                .thenReturn(new DashboardSummaryResponse.Procurement(0, 0));

        DashboardSummaryResponse response = dashboardService.getSummary(HQ, HQ_ROLE);

        assertThat(response.sales().requestedCount()).isEqualTo(1);
        assertThat(response.sales().approvedCount()).isEqualTo(2);
        assertThat(response.generatedAt())
                .isEqualTo(OffsetDateTime.parse("2026-12-08T09:00:00+09:00"));
        assertThat(response.unavailableServices()).isEmpty();
    }

    @Test
    @DisplayName("본사는 Inventory의 재고 KPI 4종을 함께 받는다")
    void getSummary_hq_includesInventoryKpi() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(0, 0, 0, 0, 0, 0, 0));
        when(inventorySummaryClient.getSummary())
                .thenReturn(new DashboardSummaryResponse.Inventory(40, 4, 3, 2));

        DashboardSummaryResponse response = dashboardService.getSummary(HQ, HQ_ROLE);

        assertThat(response.inventory())
                .isEqualTo(new DashboardSummaryResponse.Inventory(40, 4, 3, 2));
    }

    @Test
    @DisplayName("본사는 요청자의 역할을 Procurement에 넘겨 구매 KPI 2종을 받는다")
    void getSummary_hq_includesProcurementKpi() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(0, 0, 0, 0, 0, 0, 0));
        when(procurementSummaryClient.getSummary(HQ_ROLE))
                .thenReturn(new DashboardSummaryResponse.Procurement(4, 1));

        DashboardSummaryResponse response = dashboardService.getSummary(HQ, HQ_ROLE);

        assertThat(response.procurement())
                .isEqualTo(new DashboardSummaryResponse.Procurement(4, 1));
    }

    @Test
    @DisplayName("Inventory 조회가 실패하면 재고 KPI만 null이고 나머지는 그대로 응답한다")
    void getSummary_inventoryDown_onlyInventoryIsNull() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        when(inventorySummaryClient.getSummary()).thenThrow(new ResourceAccessException("timeout"));
        when(procurementSummaryClient.getSummary(HQ_ROLE))
                .thenReturn(new DashboardSummaryResponse.Procurement(4, 1));

        DashboardSummaryResponse response = dashboardService.getSummary(HQ, HQ_ROLE);

        assertThat(response.inventory()).isNull();
        assertThat(response.procurement())
                .isEqualTo(new DashboardSummaryResponse.Procurement(4, 1));
        assertThat(response.sales().approvedCount()).isEqualTo(2);
        assertThat(response.unavailableServices()).containsExactly("inventory");
    }

    @Test
    @DisplayName("Inventory와 Procurement가 모두 실패해도 발주 KPI는 200으로 응답한다")
    void getSummary_bothDown_stillReturnsSalesKpi() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        when(inventorySummaryClient.getSummary()).thenThrow(new ResourceAccessException("timeout"));
        when(procurementSummaryClient.getSummary(HQ_ROLE))
                .thenThrow(new ResourceAccessException("timeout"));

        DashboardSummaryResponse response = dashboardService.getSummary(HQ, HQ_ROLE);

        assertThat(response.inventory()).isNull();
        assertThat(response.procurement()).isNull();
        assertThat(response.sales().requestedCount()).isEqualTo(1);
        assertThat(response.unavailableServices()).containsExactly("inventory", "procurement");
    }

    @Test
    @DisplayName("지점은 대시보드를 조회할 수 없고 집계도 하지 않는다")
    void getSummary_branch_forbidden() {
        assertThatThrownBy(() -> dashboardService.getSummary(BRANCH, "BRANCH_MANAGER"))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.FORBIDDEN));

        verifyNoInteractions(salesOrderService);
    }

    @Test
    @DisplayName("본사는 승인 대기 탭에서 REQUESTED 발주를 품목 요약과 함께 받는다")
    void getTodos_hq_approvalPending() {
        SalesOrder order = SalesOrder.request("SO-2026-0012", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, LocalDate.of(2026, 12, 15),
                "BR003", null, "todo-test", "hash");
        order.addLine("OIL-FLT-001", "오일 필터", 12000, 2);
        order.addLine("BRK-PAD-001", "브레이크 패드", 30000, 1);
        when(salesOrderRepository.findTop7ByStatusOrderByRequestedAtDescIdDesc(SalesOrderStatus.REQUESTED))
                .thenReturn(List.of(order));

        DashboardTodosResponse response = dashboardService.getTodos(HQ, HQ_ROLE, null);

        assertThat(response.approvalPending()).singleElement().satisfies(item -> {
            assertThat(item.soNumber()).isEqualTo("SO-2026-0012");
            assertThat(item.toWarehouseCode()).isEqualTo("WH-BR-001");
            assertThat(item.summary()).isEqualTo("오일 필터 외 1건");
            assertThat(item.date()).isEqualTo(LocalDate.of(2026, 12, 8));
        });
    }

    @Test
    @DisplayName("지점은 할 일 목록을 조회할 수 없고 발주도 읽지 않는다")
    void getTodos_branch_forbidden() {
        assertThatThrownBy(() -> dashboardService.getTodos(BRANCH, "BRANCH_MANAGER", null))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.FORBIDDEN));

        verifyNoInteractions(salesOrderRepository);
    }

    @Test
    @DisplayName("본사는 입고 대기 탭에서 APPROVED 발주를 승인일과 함께 받는다")
    void getTodos_hq_receiptPending() {
        SalesOrder order = SalesOrder.request("SO-2026-0015", "WH-HQ-001", "WH-BR-002",
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, LocalDate.of(2026, 12, 15),
                "BR003", null, "todo-test-2", "hash");
        order.addLine("OIL-FLT-001", "오일 필터", 12000, 2);
        order.approve("HQ001", LocalDate.of(2026, 12, 10));
        when(salesOrderRepository.findTop7ByStatusOrderByApprovedAtDescIdDesc(SalesOrderStatus.APPROVED))
                .thenReturn(List.of(order));

        DashboardTodosResponse response = dashboardService.getTodos(HQ, HQ_ROLE, null);

        assertThat(response.receiptPending()).singleElement().satisfies(item -> {
            assertThat(item.soNumber()).isEqualTo("SO-2026-0015");
            assertThat(item.toWarehouseCode()).isEqualTo("WH-BR-002");
            assertThat(item.summary()).isEqualTo("오일 필터");
            assertThat(item.date()).isEqualTo(LocalDate.of(2026, 12, 10));
        });
    }

    @Test
    @DisplayName("할 일 항목의 지점명은 창고 코드마다 한 번만 조회해 채운다")
    void getTodos_hq_fillsBranchName() {
        when(salesOrderRepository.findTop7ByStatusOrderByRequestedAtDescIdDesc(SalesOrderStatus.REQUESTED))
                .thenReturn(List.of(todoOrder("SO-2026-0011", "WH-BR-001"), todoOrder("SO-2026-0012", "WH-BR-001")));
        when(salesOrderRepository.findTop7ByStatusOrderByApprovedAtDescIdDesc(SalesOrderStatus.APPROVED))
                .thenReturn(List.of(todoOrder("SO-2026-0015", "WH-BR-002")));
        when(warehouseNameClient.getName("WH-BR-001")).thenReturn("강남점");
        when(warehouseNameClient.getName("WH-BR-002")).thenReturn("서초점");

        DashboardTodosResponse response = dashboardService.getTodos(HQ, HQ_ROLE, null);

        assertThat(response.approvalPending()).extracting(DashboardTodosResponse.SalesOrderTodo::branchName)
                .containsExactly("강남점", "강남점");
        assertThat(response.receiptPending()).extracting(DashboardTodosResponse.SalesOrderTodo::branchName)
                .containsExactly("서초점");
        verify(warehouseNameClient, times(1)).getName("WH-BR-001");
        assertThat(response.unavailableServices()).isEmpty();
    }

    @Test
    @DisplayName("본사 할 일의 두 외부 조회는 병행하고 응답을 캐시하지 않는다")
    void getTodos_fetchesBothServicesConcurrentlyWithoutCaching() {
        when(salesOrderRepository.findTop7ByStatusOrderByRequestedAtDescIdDesc(SalesOrderStatus.REQUESTED))
                .thenReturn(List.of(todoOrder("SO-2026-0011", "WH-BR-001")));
        var procurementStarted = new CountDownLatch(1);
        when(warehouseNameClient.getName("WH-BR-001")).thenAnswer(invocation -> {
            assertThat(procurementStarted.await(2, TimeUnit.SECONDS)).isTrue();
            return "강남점";
        });
        when(procurementTodoClient.findConfirmedOrders(eq(HQ_ROLE), any(), any())).thenAnswer(invocation -> {
            procurementStarted.countDown();
            return List.of();
        });

        assertThat(dashboardService.getTodos(HQ, HQ_ROLE, null).unavailableServices()).isEmpty();
        assertThat(dashboardService.getTodos(HQ, HQ_ROLE, null).unavailableServices()).isEmpty();

        verify(warehouseNameClient, times(2)).getName("WH-BR-001");
        verify(procurementTodoClient, times(2)).findConfirmedOrders(eq(HQ_ROLE), any(), any());
    }

    @Test
    @DisplayName("Inventory 조회가 실패하면 지점명만 null이고 목록은 그대로 응답하며 더 호출하지 않는다")
    void getTodos_inventoryFails_branchNameNull() {
        when(salesOrderRepository.findTop7ByStatusOrderByRequestedAtDescIdDesc(SalesOrderStatus.REQUESTED))
                .thenReturn(List.of(todoOrder("SO-2026-0011", "WH-BR-001"), todoOrder("SO-2026-0012", "WH-BR-002")));
        when(warehouseNameClient.getName("WH-BR-001")).thenThrow(new ResourceAccessException("timeout"));

        DashboardTodosResponse response = dashboardService.getTodos(HQ, HQ_ROLE, null);

        assertThat(response.approvalPending()).hasSize(2)
                .extracting(DashboardTodosResponse.SalesOrderTodo::branchName)
                .containsOnlyNulls();
        assertThat(response.unavailableServices()).containsExactly("inventory");
        verify(warehouseNameClient, never()).getName("WH-BR-002");
    }

    @Test
    @DisplayName("지연 탭은 도착 희망일이 지난 APPROVED 발주를 지연 일수와 지점명으로 받는다")
    void getTodos_hq_delayedSalesOrders() {
        // 테스트 시계 기준 오늘은 2026-12-08이라 12-05 희망일은 3일 지연임
        SalesOrder order = SalesOrder.request("SO-2026-0009", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 11, 28), SalesOrderPriority.NORMAL, LocalDate.of(2026, 12, 5),
                "BR003", null, "delayed-test", "hash");
        order.addLine("OIL-FLT-001", "오일 필터", 12000, 2);
        order.approve("HQ001", LocalDate.of(2026, 11, 30));
        when(salesOrderRepository.findTop7ByStatusAndDesiredDateBeforeOrderByDesiredDateAscIdDesc(
                SalesOrderStatus.APPROVED, LocalDate.of(2026, 12, 8)))
                .thenReturn(List.of(order));
        when(warehouseNameClient.getName("WH-BR-001")).thenReturn("강남점");

        DashboardTodosResponse response = dashboardService.getTodos(HQ, HQ_ROLE, null);

        assertThat(response.delayed()).singleElement().satisfies(item -> {
            assertThat(item.type()).isEqualTo(DashboardTodosResponse.DelayedType.SALES_ORDER);
            assertThat(item.no()).isEqualTo("SO-2026-0009");
            assertThat(item.counterpart()).isEqualTo("강남점");
            assertThat(item.delayDays()).isEqualTo(3);
        });
    }

    @Test
    @DisplayName("지연 탭은 지연된 구매 주문을 발주와 합쳐 지연 일수가 큰 순서로 준다")
    void getTodos_hq_mergesDelayedPurchaseOrders() {
        stubDelayedSalesOrder();
        // 조회 기간은 Procurement 최대치(365일)에 맞춰 오늘 포함 365일로 요청함
        when(procurementTodoClient.findConfirmedOrders(HQ_ROLE, LocalDate.of(2025, 12, 9), LocalDate.of(2026, 12, 8)))
                .thenReturn(List.of(
                        new ProcurementTodoClient.PurchaseOrderItem("PO-2026-0003", "한빛상사", LocalDate.of(2026, 12, 1)),
                        // 도착 예정일이 오늘이면 아직 지연이 아님
                        new ProcurementTodoClient.PurchaseOrderItem("PO-2026-0004", "대한부품", LocalDate.of(2026, 12, 8))));

        DashboardTodosResponse response = dashboardService.getTodos(HQ, HQ_ROLE, null);

        assertThat(response.delayed()).extracting(
                        DashboardTodosResponse.DelayedTodo::type,
                        DashboardTodosResponse.DelayedTodo::no,
                        DashboardTodosResponse.DelayedTodo::counterpart,
                        DashboardTodosResponse.DelayedTodo::delayDays)
                .containsExactly(
                        tuple(DashboardTodosResponse.DelayedType.PURCHASE_ORDER, "PO-2026-0003", "한빛상사", 7L),
                        tuple(DashboardTodosResponse.DelayedType.SALES_ORDER, "SO-2026-0009", "강남점", 3L));
        assertThat(response.unavailableServices()).isEmpty();
    }

    @Test
    @DisplayName("Procurement 조회가 실패하면 발주 지연만 응답하고 지점명은 그대로 채운다")
    void getTodos_procurementFails_onlySalesOrderDelayed() {
        stubDelayedSalesOrder();
        when(procurementTodoClient.findConfirmedOrders(HQ_ROLE, LocalDate.of(2025, 12, 9), LocalDate.of(2026, 12, 8)))
                .thenThrow(new ResourceAccessException("timeout"));

        DashboardTodosResponse response = dashboardService.getTodos(HQ, HQ_ROLE, null);

        assertThat(response.delayed()).singleElement().satisfies(item -> {
            assertThat(item.type()).isEqualTo(DashboardTodosResponse.DelayedType.SALES_ORDER);
            assertThat(item.counterpart()).isEqualTo("강남점");
        });
        assertThat(response.unavailableServices()).containsExactly("procurement");
    }

    @Test
    @DisplayName("type이 DELAYED면 지연 탭만 계산하고 다른 탭은 null이며 조회도 하지 않는다")
    void getTodos_typeDelayed_onlyDelayedTab() {
        stubDelayedSalesOrder();

        DashboardTodosResponse response = dashboardService.getTodos(HQ, HQ_ROLE, DashboardTodoType.DELAYED);

        assertThat(response.approvalPending()).isNull();
        assertThat(response.receiptPending()).isNull();
        assertThat(response.delayed()).singleElement()
                .satisfies(item -> assertThat(item.no()).isEqualTo("SO-2026-0009"));
        verify(salesOrderRepository, never()).findTop7ByStatusOrderByRequestedAtDescIdDesc(any());
        verify(salesOrderRepository, never()).findTop7ByStatusOrderByApprovedAtDescIdDesc(any());
    }

    @Test
    @DisplayName("type이 APPROVAL_PENDING이면 승인 대기 탭만 채우고 Procurement는 호출하지 않는다")
    void getTodos_typeApprovalPending_skipsOtherTabs() {
        when(salesOrderRepository.findTop7ByStatusOrderByRequestedAtDescIdDesc(SalesOrderStatus.REQUESTED))
                .thenReturn(List.of(todoOrder("SO-2026-0011", "WH-BR-001")));
        when(warehouseNameClient.getName("WH-BR-001")).thenReturn("강남점");

        DashboardTodosResponse response =
                dashboardService.getTodos(HQ, HQ_ROLE, DashboardTodoType.APPROVAL_PENDING);

        assertThat(response.approvalPending()).hasSize(1);
        assertThat(response.receiptPending()).isNull();
        assertThat(response.delayed()).isNull();
        verifyNoInteractions(procurementTodoClient);
        verify(salesOrderRepository, never()).findTop7ByStatusOrderByApprovedAtDescIdDesc(any());
    }

    // 테스트 시계 기준 오늘은 2026-12-08이라 12-05 희망일은 3일 지연임
    private void stubDelayedSalesOrder() {
        SalesOrder order = SalesOrder.request("SO-2026-0009", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 11, 28), SalesOrderPriority.NORMAL, LocalDate.of(2026, 12, 5),
                "BR003", null, "delayed-merge-test", "hash");
        order.addLine("OIL-FLT-001", "오일 필터", 12000, 2);
        order.approve("HQ001", LocalDate.of(2026, 11, 30));
        when(salesOrderRepository.findTop7ByStatusAndDesiredDateBeforeOrderByDesiredDateAscIdDesc(
                SalesOrderStatus.APPROVED, LocalDate.of(2026, 12, 8)))
                .thenReturn(List.of(order));
        when(warehouseNameClient.getName("WH-BR-001")).thenReturn("강남점");
    }

    @Test
    @DisplayName("본사는 지점 운영 요약을 조회할 수 없다")
    void getBranchSummary_hq_forbidden() {
        assertThatThrownBy(() -> dashboardService.getBranchSummary(HQ, null, null))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.FORBIDDEN));
    }

    @Test
    @DisplayName("시작일이 종료일보다 늦으면 지점 운영 요약 조회는 400이다")
    void getBranchSummary_fromAfterTo_validationError() {
        assertThatThrownBy(() -> dashboardService.getBranchSummary(
                BRANCH, LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 8)))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.VALIDATION_ERROR));
    }

    @Test
    @DisplayName("지점은 자기 지점의 입고 대기(APPROVED) 건수를 받는다")
    void getBranchSummary_branch_awaitingReceiptCount() {
        when(salesOrderService.getKpi(BRANCH)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        when(salesOrderRepository.sumReceived(eq("WH-BR-001"), any(), any()))
                .thenReturn(new SalesOrderReceivedSummary(0, 0));

        BranchDashboardResponse response = dashboardService.getBranchSummary(BRANCH, null, null);

        assertThat(response.awaitingReceiptCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("지점은 지정한 기간의 입고 건수와 공급가액을 받는다")
    void getBranchSummary_branch_receivedInPeriod() {
        when(salesOrderService.getKpi(BRANCH)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        when(salesOrderRepository.sumReceived("WH-BR-001", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5)))
                .thenReturn(new SalesOrderReceivedSummary(7, 1240000));

        BranchDashboardResponse response = dashboardService.getBranchSummary(
                BRANCH, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5));

        assertThat(response.receivedOrderCount()).isEqualTo(7);
        assertThat(response.receivedSupplyAmount()).isEqualTo(1240000);
    }

    @Test
    @DisplayName("기간을 생략하면 이번 달 1일부터 오늘까지로 집계한다")
    void getBranchSummary_noPeriod_defaultsToThisMonth() {
        when(salesOrderService.getKpi(BRANCH)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        // 고정 시계의 오늘은 2026-12-08
        when(salesOrderRepository.sumReceived("WH-BR-001", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8)))
                .thenReturn(new SalesOrderReceivedSummary(2, 25000));

        BranchDashboardResponse response = dashboardService.getBranchSummary(BRANCH, null, null);

        assertThat(response.receivedOrderCount()).isEqualTo(2);
        assertThat(response.receivedSupplyAmount()).isEqualTo(25000);
    }

    @Test
    @DisplayName("지점은 자기 지점 창고의 재고 부족과 품절 SKU 수를 받는다")
    void getBranchSummary_branch_stockCounts() {
        when(salesOrderService.getKpi(BRANCH)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        when(salesOrderRepository.sumReceived(eq("WH-BR-001"), any(), any()))
                .thenReturn(new SalesOrderReceivedSummary(0, 0));
        when(inventorySummaryClient.getSummary("WH-BR-001"))
                .thenReturn(new DashboardSummaryResponse.Inventory(12, 2, 1, 0));

        BranchDashboardResponse response = dashboardService.getBranchSummary(BRANCH, null, null);

        assertThat(response.lowStockSkuCount()).isEqualTo(2);
        assertThat(response.outOfStockSkuCount()).isEqualTo(1);
        assertThat(response.unavailableServices()).isEmpty();
    }

    @Test
    @DisplayName("Inventory 호출이 실패하면 재고 필드만 null이고 나머지는 그대로 200 응답에 담는다")
    void getBranchSummary_inventoryFails_nullAndUnavailable() {
        when(salesOrderService.getKpi(BRANCH)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0, 0, 0, 0));
        when(salesOrderRepository.sumReceived(eq("WH-BR-001"), any(), any()))
                .thenReturn(new SalesOrderReceivedSummary(7, 1240000));
        when(inventorySummaryClient.getSummary("WH-BR-001")).thenThrow(new ResourceAccessException("timeout"));

        BranchDashboardResponse response = dashboardService.getBranchSummary(BRANCH, null, null);

        assertThat(response.lowStockSkuCount()).isNull();
        assertThat(response.outOfStockSkuCount()).isNull();
        assertThat(response.unavailableServices()).containsExactly("inventory");
        assertThat(response.awaitingReceiptCount()).isEqualTo(2);
        assertThat(response.receivedOrderCount()).isEqualTo(7);
    }

    @Test
    @DisplayName("발주 상태별 건수는 오늘 포함 days일 기간으로 집계하고 건수가 없는 상태는 0으로 채운다")
    void getCharts_salesOrderStatus_periodAndZeroFill() {
        // 고정 시계의 오늘은 12-08이라 7일이면 12-02부터 12-08까지임
        when(salesOrderRepository.countByStatus(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 8)))
                .thenReturn(List.of(
                        new SalesOrderStatusCount(SalesOrderStatus.REQUESTED, 3),
                        new SalesOrderStatusCount(SalesOrderStatus.APPROVED, 2)));

        DashboardChartsResponse response = dashboardService.getCharts(HQ, HQ_ROLE, 7);

        assertThat(response.salesOrderStatus()).containsExactly(
                entry(SalesOrderStatus.REQUESTED, 3L),
                entry(SalesOrderStatus.APPROVED, 2L),
                entry(SalesOrderStatus.REJECTED, 0L),
                entry(SalesOrderStatus.RECEIVED, 0L),
                entry(SalesOrderStatus.CANCELED, 0L));
    }

    @Test
    @DisplayName("일별 입출고는 days일 동안 오래된 날부터 하루에 한 항목씩 입고와 출고 건수를 담는다")
    void getCharts_dailyMovements_oneEntryPerDayOldestFirst() {
        LocalDate from = LocalDate.of(2026, 12, 6);
        LocalDate today = LocalDate.of(2026, 12, 8);
        var days = List.of(
                new DashboardChartsResponse.DailyMovement(from, 5, 1),
                new DashboardChartsResponse.DailyMovement(from.plusDays(1), 0, 2),
                new DashboardChartsResponse.DailyMovement(today, 4, 3));
        when(inventoryMovementClient.getDailyMovements(from, today)).thenReturn(days);

        DashboardChartsResponse response = dashboardService.getCharts(HQ, HQ_ROLE, 3);

        assertThat(response.dailyMovements()).containsExactlyElementsOf(days);
        assertThat(response.unavailableServices()).isEmpty();
        verify(inventoryMovementClient).getDailyMovements(from, today);
    }

    @Test
    @DisplayName("구매 주문 상태별 건수는 상태마다 같은 기간으로 조회해 DRAFT, CONFIRMED, RECEIVED, CANCELED 순서로 담는다")
    void getCharts_purchaseOrderStatus_countsEachStatusInPeriod() {
        LocalDate from = LocalDate.of(2026, 12, 2);
        LocalDate to = LocalDate.of(2026, 12, 8);
        when(procurementStatusClient.count(HQ_ROLE, "DRAFT", from, to)).thenReturn(1L);
        when(procurementStatusClient.count(HQ_ROLE, "CONFIRMED", from, to)).thenReturn(4L);
        when(procurementStatusClient.count(HQ_ROLE, "RECEIVED", from, to)).thenReturn(6L);
        when(procurementStatusClient.count(HQ_ROLE, "CANCELED", from, to)).thenReturn(0L);

        DashboardChartsResponse response = dashboardService.getCharts(HQ, HQ_ROLE, 7);

        assertThat(response.purchaseOrderStatus()).containsExactly(
                entry("DRAFT", 1L),
                entry("CONFIRMED", 4L),
                entry("RECEIVED", 6L),
                entry("CANCELED", 0L));
    }

    @Test
    @DisplayName("차트는 기간과 Procurement 역할별로 성공 집계만 재사용한다")
    void getCharts_cachesSuccessfulAggregatesByPeriodAndRole() {
        LocalDate today = LocalDate.of(2026, 12, 8);
        when(inventoryMovementClient.getDailyMovements(today, today))
                .thenThrow(new ResourceAccessException("timeout"))
                .thenReturn(List.of(new DashboardChartsResponse.DailyMovement(today, 3, 0)));
        when(inventoryMovementClient.getDailyMovements(today.minusDays(1), today))
                .thenReturn(emptyMovements(today.minusDays(1), today));

        var failed = dashboardService.getCharts(HQ, HQ_ROLE, 1);
        assertThat(failed.dailyMovements()).isNull();
        assertThat(failed.unavailableServices()).containsExactly("inventory");
        var recovered = dashboardService.getCharts(HQ, HQ_ROLE, 1);
        assertThat(recovered.dailyMovements()).containsExactly(new DashboardChartsResponse.DailyMovement(today, 3, 0));
        assertThat(dashboardService.getCharts(HQ, HQ_ROLE, 1).dailyMovements())
                .isEqualTo(recovered.dailyMovements());
        assertThat(dashboardService.getCharts(HQ, "HQ_STAFF", 1).dailyMovements())
                .isEqualTo(recovered.dailyMovements());
        assertThat(dashboardService.getCharts(HQ, HQ_ROLE, 2).dailyMovements()).hasSize(2);

        verify(inventoryMovementClient, times(2)).getDailyMovements(today, today);
        verify(inventoryMovementClient).getDailyMovements(today.minusDays(1), today);
        verify(procurementStatusClient, times(4)).count(eq(HQ_ROLE), any(), eq(today), eq(today));
        verify(procurementStatusClient, times(4)).count(eq("HQ_STAFF"), any(), eq(today), eq(today));
        verify(procurementStatusClient, times(4)).count(eq(HQ_ROLE), any(), eq(today.minusDays(1)), eq(today));
    }

    @Test
    @DisplayName("여러 차트를 동시에 조회해도 외부 호출의 동시 실행 수는 8개 이하다")
    void getCharts_limitsConcurrentCallsAcrossRequests() throws Exception {
        var active = new AtomicInteger();
        var peak = new AtomicInteger();
        var reachedLimit = new CountDownLatch(8);
        var release = new CountDownLatch(1);
        Answer<Long> delayedCount = invocation -> {
            int count = active.incrementAndGet();
            peak.accumulateAndGet(count, Math::max);
            reachedLimit.countDown();
            try {
                assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
                return 1L;
            } finally {
                active.decrementAndGet();
            }
        };
        when(inventoryMovementClient.getDailyMovements(any(), any())).thenAnswer(invocation -> {
            delayedCount.answer(invocation);
            return emptyMovements(invocation.getArgument(0), invocation.getArgument(1));
        });
        when(procurementStatusClient.count(any(), any(), any(), any())).thenAnswer(delayedCount);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> dashboardService.getCharts(HQ, HQ_ROLE, 5));
            var second = executor.submit(() -> dashboardService.getCharts(HQ, HQ_ROLE, 6));
            try {
                assertThat(reachedLimit.await(3, TimeUnit.SECONDS)).isTrue();
            } finally {
                release.countDown();
            }

            assertThat(first.get(5, TimeUnit.SECONDS).unavailableServices()).isEmpty();
            assertThat(second.get(5, TimeUnit.SECONDS).unavailableServices()).isEmpty();
        }

        assertThat(peak.get()).isEqualTo(8);
    }

    private List<DashboardChartsResponse.DailyMovement> emptyMovements(LocalDate from, LocalDate to) {
        return from.datesUntil(to.plusDays(1))
                .map(date -> new DashboardChartsResponse.DailyMovement(date, 0, 0))
                .toList();
    }

    // 동작 2에서 만든 실패 처리가 처음부터 통과함. Procurement 실패까지 함께 확인함
    @Test
    @DisplayName("Inventory와 Procurement 호출이 실패하면 해당 필드만 null이고 발주 상태 건수는 그대로 200 응답에 담는다")
    void getCharts_externalFails_nullAndUnavailable() {
        when(inventoryMovementClient.getDailyMovements(any(), any())).thenThrow(new ResourceAccessException("timeout"));
        when(procurementStatusClient.count(eq(HQ_ROLE), any(), any(), any()))
                .thenThrow(new ResourceAccessException("timeout"));

        DashboardChartsResponse response = dashboardService.getCharts(HQ, HQ_ROLE, 7);

        assertThat(response.dailyMovements()).isNull();
        assertThat(response.purchaseOrderStatus()).isNull();
        assertThat(response.salesOrderStatus()).hasSize(5);
        assertThat(response.unavailableServices()).containsExactly("inventory", "procurement");
    }

    @Test
    @DisplayName("지점은 차트를 조회할 수 없고 집계와 외부 호출도 하지 않는다")
    void getCharts_branch_forbidden() {
        assertThatThrownBy(() -> dashboardService.getCharts(BRANCH, "BRANCH_MANAGER", 7))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.FORBIDDEN));

        verifyNoInteractions(salesOrderRepository, inventoryMovementClient, procurementStatusClient);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 31})
    @DisplayName("조회 일수가 1~30을 벗어나면 400이고 집계와 외부 호출도 하지 않는다")
    void getCharts_daysOutOfRange_badRequest(int days) {
        assertThatThrownBy(() -> dashboardService.getCharts(HQ, HQ_ROLE, days))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.VALIDATION_ERROR));

        verifyNoInteractions(salesOrderRepository, inventoryMovementClient, procurementStatusClient);
    }

    private SalesOrder todoOrder(String soNumber, String toWarehouseCode) {
        SalesOrder order = SalesOrder.request(soNumber, "WH-HQ-001", toWarehouseCode,
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, LocalDate.of(2026, 12, 15),
                "BR003", null, "key-" + soNumber, "hash");
        order.addLine("OIL-FLT-001", "오일 필터", 12000, 2);
        return order;
    }
}
