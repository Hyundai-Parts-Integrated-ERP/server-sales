package com.allright.serversales.dashboard.service;

import com.allright.serversales.dashboard.client.InventorySummaryClient;
import com.allright.serversales.dashboard.client.ProcurementSummaryClient;
import com.allright.serversales.dashboard.dto.DashboardSummaryResponse;
import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.salesorder.dto.SalesOrderKpiResponse;
import com.allright.serversales.salesorder.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestClientException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final SalesOrderService salesOrderService;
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