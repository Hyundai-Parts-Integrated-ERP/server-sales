package com.allright.serversales.salesorder.controller;

import com.allright.serversales.global.auth.AuthHeaders;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.global.exception.ErrorResponse;
import com.allright.serversales.salesorder.controller.docs.SalesOrderInternalControllerDocs;
import com.allright.serversales.salesorder.dto.response.SalesOrderActivityResponse;
import com.allright.serversales.salesorder.dto.response.SalesOrderKpiResponse;
import com.allright.serversales.salesorder.service.SalesOrderActivityService;
import com.allright.serversales.salesorder.service.SalesOrderService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

// 외부 API와 경로 앞부분이 다르고, Gateway에 노출하지 않는 API라 따로 둠
@RestController
@RequestMapping("/internal/sales-orders")
public class SalesOrderInternalController implements SalesOrderInternalControllerDocs {

    private final SalesOrderService salesOrderService;
    private final SalesOrderActivityService salesOrderActivityService;
    private final String internalToken;

    public SalesOrderInternalController(
            SalesOrderService salesOrderService,
            SalesOrderActivityService salesOrderActivityService,
            @Value("${internal.token}") String internalToken) {
        this.salesOrderService = salesOrderService;
        this.salesOrderActivityService = salesOrderActivityService;
        this.internalToken = internalToken;
    }

    @Override
    @GetMapping("/summary")
    public SalesOrderKpiResponse getBranchKpi(@RequestParam String branchCode) {
        return salesOrderService.getBranchKpi(branchCode);
    }

    @Override
    @GetMapping("/activities")
    public List<SalesOrderActivityResponse> getRecentActivities(
            @RequestHeader(value = AuthHeaders.INTERNAL_TOKEN, required = false) String token,
            @RequestParam(value = "employeeNumber", required = false) String employeeNumber) {
        if (internalToken.isBlank() || token == null || !MessageDigest.isEqual(
                internalToken.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED);
        }

        if (employeeNumber == null || employeeNumber.isBlank() || employeeNumber.length() > 30) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation(
                            "employeeNumber", "사번은 공백이 아닌 30자 이하의 값이어야 합니다")));
        }

        return salesOrderActivityService.getRecentActivities(employeeNumber);
    }
}
