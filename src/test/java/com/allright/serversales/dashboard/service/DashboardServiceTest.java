package com.allright.serversales.dashboard.service;

import com.allright.serversales.dashboard.client.InventorySummaryClient;
import com.allright.serversales.dashboard.client.ProcurementSummaryClient;
import com.allright.serversales.dashboard.dto.DashboardSummaryResponse;
import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.salesorder.dto.SalesOrderKpiResponse;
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
import java.time.OffsetDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    private InventorySummaryClient inventorySummaryClient;

    @Mock
    private ProcurementSummaryClient procurementSummaryClient;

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
}
