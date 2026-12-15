package com.allright.serversales.dashboard.service;

import com.allright.serversales.dashboard.client.InventorySummaryClient;
import com.allright.serversales.dashboard.client.ProcurementSummaryClient;
import com.allright.serversales.dashboard.client.ProcurementTodoClient;
import com.allright.serversales.dashboard.client.WarehouseNameClient;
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
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import com.allright.serversales.salesorder.service.SalesOrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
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

    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-12-08T00:00:00Z"),
            ZoneId.of("Asia/Seoul"));

    @InjectMocks
    private DashboardService dashboardService;

    @Test
    @DisplayName("본사는 전체 지점의 요청 건수와 승인 건수를 받는다")
    void getSummary_hq_returnsSalesKpi() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0));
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
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(0, 0, 0, 0));
        when(inventorySummaryClient.getSummary())
                .thenReturn(new DashboardSummaryResponse.Inventory(40, 4, 3, 2));

        DashboardSummaryResponse response = dashboardService.getSummary(HQ, HQ_ROLE);

        assertThat(response.inventory())
                .isEqualTo(new DashboardSummaryResponse.Inventory(40, 4, 3, 2));
    }

    @Test
    @DisplayName("본사는 요청자의 역할을 Procurement에 넘겨 구매 KPI 2종을 받는다")
    void getSummary_hq_includesProcurementKpi() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(0, 0, 0, 0));
        when(procurementSummaryClient.getSummary(HQ_ROLE))
                .thenReturn(new DashboardSummaryResponse.Procurement(4, 1));

        DashboardSummaryResponse response = dashboardService.getSummary(HQ, HQ_ROLE);

        assertThat(response.procurement())
                .isEqualTo(new DashboardSummaryResponse.Procurement(4, 1));
    }

    @Test
    @DisplayName("Inventory 조회가 실패하면 재고 KPI만 null이고 나머지는 그대로 응답한다")
    void getSummary_inventoryDown_onlyInventoryIsNull() {
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0));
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
        when(salesOrderService.getKpi(HQ)).thenReturn(new SalesOrderKpiResponse(3, 1, 2, 0));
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

    private SalesOrder todoOrder(String soNumber, String toWarehouseCode) {
        SalesOrder order = SalesOrder.request(soNumber, "WH-HQ-001", toWarehouseCode,
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, LocalDate.of(2026, 12, 15),
                "BR003", null, "key-" + soNumber, "hash");
        order.addLine("OIL-FLT-001", "오일 필터", 12000, 2);
        return order;
    }
}
