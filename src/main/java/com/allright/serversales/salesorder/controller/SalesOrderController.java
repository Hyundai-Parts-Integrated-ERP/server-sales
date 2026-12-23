package com.allright.serversales.salesorder.controller;

import com.allright.serversales.global.auth.AuthHeaders;
import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.response.PageQuery;
import com.allright.serversales.global.response.PageResponse;
import com.allright.serversales.salesorder.controller.docs.SalesOrderControllerDocs;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCondition;
import com.allright.serversales.salesorder.dto.SalesOrderSort;
import com.allright.serversales.salesorder.dto.request.SalesOrderCancelRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderCreateRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderReceiveRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderRejectRequest;
import com.allright.serversales.salesorder.dto.response.SalesOrderAvailabilityResponse;
import com.allright.serversales.salesorder.dto.response.SalesOrderKpiResponse;
import com.allright.serversales.salesorder.dto.response.SalesOrderResponse;
import com.allright.serversales.salesorder.dto.response.SalesOrderSummaryResponse;
import com.allright.serversales.salesorder.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/sales/sales-orders")
public class SalesOrderController implements SalesOrderControllerDocs {

    private final SalesOrderService salesOrderService;

    @Override
    @PostMapping
    public ResponseEntity<SalesOrderResponse> create(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            @RequestHeader(value = AuthHeaders.EMPLOYEE_NUMBER) String employeeNumber,
            @RequestHeader(value = "Idempotency-Key") String idempotencyKey,
            @RequestBody SalesOrderCreateRequest request) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        SalesOrderResponse response = salesOrderService.create(tenancy, employeeNumber, idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Override
    @GetMapping("/summary")
    public SalesOrderKpiResponse getKpi(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        return salesOrderService.getKpi(tenancy);
    }

    @Override
    @GetMapping("/{soNumber}")
    public ResponseEntity<SalesOrderResponse> getDetail(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            @PathVariable String soNumber) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        return ResponseEntity.ok(salesOrderService.getDetail(tenancy, soNumber));
    }

    @Override
    @GetMapping("/{soNumber}/availability")
    public SalesOrderAvailabilityResponse getAvailability(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            @PathVariable String soNumber,
            // 생략하면 서비스가 발주의 출고 창고를 사용함
            @RequestParam(required = false) String warehouseCode) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        return salesOrderService.getAvailability(tenancy, soNumber, warehouseCode);
    }

    @Override
    @PostMapping("/{soNumber}/approve")
    public SalesOrderResponse approve(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            @RequestHeader(value = AuthHeaders.EMPLOYEE_NUMBER) String employeeNumber,
            @RequestHeader(value = AuthHeaders.ROLE, required = false) String role,
            @PathVariable String soNumber) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        return salesOrderService.approve(tenancy, employeeNumber, role, soNumber);
    }

    @Override
    @PostMapping("/{soNumber}/reject")
    public SalesOrderResponse reject(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            @RequestHeader(AuthHeaders.EMPLOYEE_NUMBER) String employeeNumber,
            @RequestHeader(value = AuthHeaders.ROLE, required = false) String role,
            @PathVariable String soNumber,
            @RequestBody SalesOrderRejectRequest request) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        return salesOrderService.reject(tenancy, employeeNumber, role, soNumber, request);
    }

    @Override
    @PostMapping("/{soNumber}/cancel")
    public SalesOrderResponse cancel(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            @RequestHeader(value = AuthHeaders.EMPLOYEE_NUMBER) String employeeNumber,
            @RequestHeader(value = AuthHeaders.ROLE, required = false) String role,
            @PathVariable String soNumber,
            @RequestBody SalesOrderCancelRequest request) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        return salesOrderService.cancel(tenancy, employeeNumber, role, soNumber, request);
    }

    @Override
    @PostMapping("/{soNumber}/receive")
    public SalesOrderResponse receive(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            @RequestHeader(AuthHeaders.EMPLOYEE_NUMBER) String employeeNumber,
            @PathVariable String soNumber,
            @RequestBody(required = false) SalesOrderReceiveRequest request) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        return salesOrderService.receive(tenancy, employeeNumber, soNumber, request);
    }

    @Override
    @GetMapping
    public PageResponse<SalesOrderSummaryResponse> search(
            @RequestHeader(value = AuthHeaders.TENANCY_TYPE, required = false) String tenancyType,
            @RequestHeader(value = AuthHeaders.TENANCY_CODE, required = false) String tenancyCode,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) List<SalesOrderStatus> statuses,
            @RequestParam(required = false) String branchCode,
            @RequestParam(required = false) String sku,
            @RequestParam(required = false) SalesOrderPriority priority,
            @RequestParam(required = false) Boolean delayed,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        return salesOrderService.search(
                tenancy,
                new SalesOrderSearchCondition(keyword, statuses, branchCode, sku, priority, delayed, from, to),
                SalesOrderSort.parse(sort),
                PageQuery.of(page, size));
    }
}
