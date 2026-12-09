package com.allright.serversales.salesorder.controller;

import com.allright.serversales.global.auth.AuthHeaders;
import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.salesorder.controller.docs.SalesOrderControllerDocs;
import com.allright.serversales.salesorder.dto.SalesOrderCreateRequest;
import com.allright.serversales.salesorder.dto.SalesOrderResponse;
import com.allright.serversales.salesorder.service.SalesOrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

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
            @RequestHeader(value = "Idempotency-Key") @NotBlank @Size(max = 100) String idempotencyKey,
            @Valid @RequestBody SalesOrderCreateRequest request) {
        Tenancy tenancy = Tenancy.of(tenancyType, tenancyCode);
        SalesOrderResponse response = salesOrderService.create(tenancy, idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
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
}
