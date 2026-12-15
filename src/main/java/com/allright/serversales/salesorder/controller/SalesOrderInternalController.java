package com.allright.serversales.salesorder.controller;

import com.allright.serversales.salesorder.controller.docs.SalesOrderInternalControllerDocs;
import com.allright.serversales.salesorder.dto.SalesOrderKpiResponse;
import com.allright.serversales.salesorder.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 외부 API와 경로 앞부분이 다르고, Gateway에 노출하지 않는 API라 따로 둠
@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/sales-orders")
public class SalesOrderInternalController implements SalesOrderInternalControllerDocs {

    private final SalesOrderService salesOrderService;

    @Override
    @GetMapping("/summary")
    public SalesOrderKpiResponse getBranchKpi(@RequestParam String branchCode) {
        return salesOrderService.getBranchKpi(branchCode);
    }
}
