package com.allright.serversales.dashboard.controller;

import com.allright.serversales.dashboard.controller.docs.DashboardControllerDocs;
import com.allright.serversales.dashboard.dto.response.BranchDashboardResponse;
import com.allright.serversales.dashboard.dto.response.DashboardChartsResponse;
import com.allright.serversales.dashboard.dto.response.DashboardSummaryResponse;
import com.allright.serversales.dashboard.dto.DashboardTodoType;
import com.allright.serversales.dashboard.dto.response.DashboardTodosResponse;
import com.allright.serversales.dashboard.service.DashboardService;
import com.allright.serversales.global.auth.AuthHeaders;
import com.allright.serversales.global.auth.Tenancy;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/sales/dashboard")
public class DashboardController implements DashboardControllerDocs {

    private final DashboardService dashboardService;

    @Override
    @GetMapping("/summary")
    public DashboardSummaryResponse getSummary(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            // Procurement가 이 헤더로 본사 권한을 다시 검사하므로 그대로 전달함
            @RequestHeader(AuthHeaders.ROLE) String role) {
        // 소속 헤더가 없으면 Tenancy.of가 401로 처리함
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        return dashboardService.getSummary(tenancy, role);
    }

    @Override
    @GetMapping("/todos")
    public DashboardTodosResponse getTodos(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            // Procurement 호출에 그대로 전달함
            @RequestHeader(AuthHeaders.ROLE) String role,
            @RequestParam(required = false) DashboardTodoType type) {
        // 소속 헤더가 없으면 Tenancy.of가 401로 처리함
        return dashboardService.getTodos(Tenancy.of(tenancyType, tenancyCode), role, type);
    }

    @Override
    @GetMapping("/branch")
    public BranchDashboardResponse getBranchSummary(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        // 소속 헤더가 없으면 Tenancy.of가 401로 처리함. 역할 헤더는 Procurement를 부르지 않아 받지 않음
        return dashboardService.getBranchSummary(Tenancy.of(tenancyType, tenancyCode), from, to);
    }

    @Override
    @GetMapping("/charts")
    public DashboardChartsResponse getCharts(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            // Procurement 호출에 그대로 전달함
            @RequestHeader(AuthHeaders.ROLE) String role,
            @RequestParam(defaultValue = "7") int days) {
        // 소속 헤더가 없으면 Tenancy.of가 401로 처리함. 숫자가 아닌 days는 Spring이 400으로 처리함
        return dashboardService.getCharts(Tenancy.of(tenancyType, tenancyCode), role, days);
    }
}
