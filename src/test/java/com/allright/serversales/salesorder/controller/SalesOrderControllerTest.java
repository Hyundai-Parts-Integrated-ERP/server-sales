package com.allright.serversales.salesorder.controller;

import com.allright.serversales.global.auth.AuthHeaders;
import com.allright.serversales.global.config.ClockConfig;
import com.allright.serversales.salesorder.client.ItemClient;
import com.allright.serversales.salesorder.client.ItemInfo;
import com.allright.serversales.salesorder.client.StockAvailability;
import com.allright.serversales.salesorder.client.StockClient;
import com.allright.serversales.salesorder.client.WarehouseClient;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderActivity;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import com.allright.serversales.salesorder.service.SalesOrderActivityService;
import com.allright.serversales.salesorder.service.SalesOrderApprovalTransactions;
import com.allright.serversales.salesorder.service.SalesOrderCreationTransactions;
import com.allright.serversales.salesorder.service.SalesOrderReceiptAttemptService;
import com.allright.serversales.salesorder.service.SalesOrderService;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.springframework.http.MediaType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SalesOrderController.class)
@Import({SalesOrderService.class, ClockConfig.class})
class SalesOrderControllerTest {

    private static final String URL = "/api/v1/sales/sales-orders/{soNumber}";
    private static final String CREATE_URL = "/api/v1/sales/sales-orders";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SalesOrderRepository salesOrderRepository;

    @MockitoBean
    private ItemClient itemClient;

    @MockitoBean
    private WarehouseClient warehouseClient;

    @MockitoBean
    private StockClient stockClient;

    @MockitoBean
    private SalesOrderReceiptAttemptService receiptAttemptService;

    @MockitoBean
    private SalesOrderApprovalTransactions approvalTransactions;

    @MockitoBean
    private SalesOrderCreationTransactions creationTransactions;

    @MockitoBean
    private SalesOrderActivityService salesOrderActivityService;

    @BeforeEach
    void acceptReceiptAttempt() {
        when(receiptAttemptService.begin(any(), any(), any(), any()))
                .thenAnswer(invocation -> new SalesOrderReceiptAttemptService.Attempt(
                        invocation.getArgument(2), invocation.getArgument(3)));
    }

    private SalesOrder orderTo(String toWarehouseCode) {
        SalesOrder order = SalesOrder.request("SO-2026-0012",
                "WH-HQ-001",
                toWarehouseCode,
                LocalDate.of(2026, 12, 8),
                SalesOrderPriority.NORMAL,
                LocalDate.of(2026, 12, 15),
                "BR003",
                "메모",
                "key-1",
                "hash");
        order.addLine("OIL-FLT-001", "오일필터", 3200L, 2);
        return order;
    }

    @Test
    @DisplayName("지점은 자기 지점의 발주를 200으로 조회한다")
    void getDetail_ownBranch_ok() throws Exception {
        when(salesOrderRepository.findBySoNumber("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-001")));

        mockMvc.perform(get(URL, "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.soNumber").value("SO-2026-0012"))
                .andExpect(jsonPath("$.lines[0].lineNo").value(1));
        verifyNoInteractions(salesOrderActivityService);
    }

    @Test
    @DisplayName("다른 지점의 발주는 404 SALES_ORDER_NOT_FOUND로 응답한다")
    void getDetail_otherBranch_notFound() throws Exception {
        when(salesOrderRepository.findBySoNumber("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-002")));

        mockMvc.perform(get(URL, "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_FOUND"));
    }

    @Test
    @DisplayName("없는 SO 번호도 404 SALES_ORDER_NOT_FOUND로 응답한다")
    void getDetail_unknownNumber_notFound() throws Exception {
        when(salesOrderRepository.findBySoNumber("SO-2026-9999")).thenReturn(Optional.empty());

        mockMvc.perform(get(URL, "SO-2026-9999")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_FOUND"));
    }

    @Test
    @DisplayName("소속 헤더가 없으면 401 UNAUTHENTICATED로 응답한다")
    void getDetail_noTenancyHeaders_unauthorized() throws Exception {
        mockMvc.perform(get(URL, "SO-2026-0012"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("작성 요청이 올바르면 201로 응답한다")
    void create_valid_created() throws Exception {
        when(warehouseClient.findSupplyWarehouseCode("WH-BR-001")).thenReturn(Optional.of("WH-HQ-001"));
        when(itemClient.lookup(List.of("OIL-FLT-001")))
                .thenReturn(Map.of("OIL-FLT-001", new ItemInfo("OIL-FLT-001", "오일필터", "EA", 3200L, true)));
        when(salesOrderRepository.nextNumberSequence()).thenReturn(1L);
        when(creationTransactions.saveRequested(any(SalesOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        String body = """
            {"desiredDate":"%s","priority":"URGENT","lines":[{"sku":"OIL-FLT-001","quantity":1000000}]}
            """.formatted(LocalDate.now().plusDays(7));

        mockMvc.perform(post(CREATE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "BR003")
                        .header("Idempotency-Key", "key-1")
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].quantity").value(1_000_000))
                .andExpect(jsonPath("$.priority").value("URGENT"))
                .andExpect(jsonPath("$.requestedBy").value("BR003"));
    }

    @Test
    @DisplayName("줄 수량이 1,000,000개를 넘으면 400 VALIDATION_ERROR로 응답한다")
    void create_quantityOverLimit_badRequest() throws Exception {
        String body = """
            {"desiredDate":"%s","lines":[{"sku":"OIL-FLT-001","quantity":1000001}]}
            """.formatted(LocalDate.now().plusDays(7));

        mockMvc.perform(post(CREATE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "BR003")
                        .header("Idempotency-Key", "key-quantity")
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("lines[0].quantity"));
    }

    @Test
    @DisplayName("도착 희망일이 없으면 400으로 응답한다")
    void create_noDesiredDate_badRequest() throws Exception {
        String body = """
            {"lines":[{"sku":"OIL-FLT-001","quantity":2}]}
            """;

        mockMvc.perform(post(CREATE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "BR003")
                        .header("Idempotency-Key", "key-2")
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("사원번호가 30자를 넘으면 400 VALIDATION_ERROR로 응답한다")
    void create_longEmployeeNumber_badRequest() throws Exception {
        String body = """
            {"desiredDate":"%s","lines":[{"sku":"OIL-FLT-001","quantity":2}]}
            """.formatted(LocalDate.now().plusDays(7));

        mockMvc.perform(post(CREATE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "B".repeat(31))
                        .header("Idempotency-Key", "key-3")
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("목록은 조건을 받아 200과 페이지로 응답한다")
    void search_ok() throws Exception {
        when(salesOrderRepository.search(any(), any()))
                .thenReturn(new PageImpl<>(List.of(orderTo("WH-BR-001")), PageRequest.of(0, 20), 1));

        mockMvc.perform(get(CREATE_URL)
                        .param("statuses", "REQUESTED", "APPROVED")
                        .param("sort", "totalQuantity,desc")
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].soNumber").value("SO-2026-0012"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("지원하지 않는 정렬 조건은 400이다")
    void search_invalidSort_badRequest() throws Exception {
        mockMvc.perform(get(CREATE_URL)
                        .param("sort", "note,asc")
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("KPI를 200으로 조회한다")
    void getKpi_ok() throws Exception {
        when(salesOrderRepository.countKpi(eq("WH-BR-001"), any()))
                .thenReturn(new SalesOrderKpiCount(1, 2, 0, 7, 4, 5));

        mockMvc.perform(get(CREATE_URL + "/summary")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeCount").value(3))
                .andExpect(jsonPath("$.approvedCount").value(2))
                .andExpect(jsonPath("$.receivedCount").value(7))
                .andExpect(jsonPath("$.canceledCount").value(4))
                .andExpect(jsonPath("$.rejectedCount").value(5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "HQ_MANAGER"})
    @DisplayName("본사가 승인하면 200과 APPROVED를 응답한다")
    void approve_ok(String role) throws Exception {
        SalesOrder order = orderTo("WH-BR-001");
        when(approvalTransactions.begin("SO-2026-0012", "HQ002"))
                .thenReturn(new SalesOrderApprovalTransactions.Attempt(order, "HQ002", true));
        when(approvalTransactions.complete(eq("SO-2026-0012"), eq("HQ002"), any(), any()))
                .thenAnswer(invocation -> {
                    order.approve("HQ002", invocation.getArgument(2));
                    return order;
                });

        mockMvc.perform(post(URL + "/approve", "SO-2026-0012")
                        .header(AuthHeaders.ROLE, role)
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ")
                        .header("X-Employee-Number", "HQ002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedBy").value("HQ002"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "HQ_MANAGER"})
    @DisplayName("본사가 거절하면 인증된 처리자로 이력을 남기고 거절 사유를 응답한다")
    void reject_ok(String role) throws Exception {
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-001")));

        when(salesOrderActivityService.record("SO-2026-0012", "HQ002", SalesOrderStatus.REJECTED))
                .thenReturn(new SalesOrderActivity("SO-2026-0012", "HQ002", SalesOrderStatus.REJECTED,
                        OffsetDateTime.parse("2026-12-09T15:00:00Z")));

        mockMvc.perform(post(URL + "/reject", "SO-2026-0012")
                        .header(AuthHeaders.ROLE, role)
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ")
                        .header(AuthHeaders.EMPLOYEE_NUMBER, "HQ002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reasonCode": "OUT_OF_STOCK", "memo": "본사 재고 없음"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectedBy").value("HQ002"))
                .andExpect(jsonPath("$.rejectedAt").value("2026-12-10"))
                .andExpect(jsonPath("$.canceledBy").doesNotExist())
                .andExpect(jsonPath("$.canceledAt").doesNotExist())
                .andExpect(jsonPath("$.rejectReasonCode").value("OUT_OF_STOCK"))
                .andExpect(jsonPath("$.rejectMemo").value("본사 재고 없음"));
        verify(salesOrderActivityService).record("SO-2026-0012", "HQ002", SalesOrderStatus.REJECTED);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" ", "1234567890123456789012345678901"})
    @DisplayName("거절 처리자 사번이 누락되거나 잘못되면 400으로 응답하고 이력을 남기지 않는다")
    void reject_invalidEmployeeNumber_badRequest(String employeeNumber) throws Exception {
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-001")));

        var request = post(URL + "/reject", "SO-2026-0012")
                .header(AuthHeaders.ROLE, "HQ_MANAGER")
                .header(AuthHeaders.TENANCY_TYPE, "HQ")
                .header(AuthHeaders.TENANCY_CODE, "HQ")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reasonCode": "OUT_OF_STOCK"}
                        """);
        if (employeeNumber != null) {
            request.header(AuthHeaders.EMPLOYEE_NUMBER, employeeNumber);
        }

        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(salesOrderRepository, salesOrderActivityService);
    }

    @Test
    @DisplayName("거절 사유 코드가 없으면 400 VALIDATION_ERROR를 응답한다")
    void reject_withoutReasonCode_badRequest() throws Exception {
        mockMvc.perform(post(URL + "/reject", "SO-2026-0012")
                        .header(AuthHeaders.ROLE, "HQ_MANAGER")
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ")
                        .header(AuthHeaders.EMPLOYEE_NUMBER, "HQ002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @ParameterizedTest
    @CsvSource({
            "approve, HQ_STAFF", "reject, HQ_STAFF", "cancel, HQ_STAFF",
            "approve, BRANCH_MANAGER", "reject, BRANCH_MANAGER", "cancel, BRANCH_MANAGER",
            "approve,", "reject,", "cancel,"
    })
    @DisplayName("본사 역할이 허용되지 않거나 누락되면 발주 조회와 재고 처리 전에 403을 응답한다")
    void hqOrderAction_forbidden(String action, String role) throws Exception {
        var request = post(URL + "/{action}", "SO-2026-0012", action)
                .header(AuthHeaders.TENANCY_TYPE, "HQ")
                .header(AuthHeaders.TENANCY_CODE, "HQ")
                .header(AuthHeaders.EMPLOYEE_NUMBER, "HQ002");
        if (role != null) {
            request.header(AuthHeaders.ROLE, role);
        }
        if ("reject".equals(action)) {
            request.contentType(MediaType.APPLICATION_JSON).content("{\"reasonCode\":\"OUT_OF_STOCK\"}");
        } else if ("cancel".equals(action)) {
            request.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"중복 발주\"}");
        }

        mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(approvalTransactions, salesOrderRepository, stockClient, salesOrderActivityService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "HQ_MANAGER"})
    @DisplayName("본사 관리자와 본사 매니저는 사유를 입력해 발주를 취소할 수 있다")
    void cancel_hq_ok(String role) throws Exception {
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-001")));

        mockMvc.perform(post(URL + "/cancel", "SO-2026-0012")
                        .header(AuthHeaders.TENANCY_TYPE, "HQ")
                        .header(AuthHeaders.TENANCY_CODE, "HQ")
                        .header(AuthHeaders.EMPLOYEE_NUMBER, "HQ002")
                        .header(AuthHeaders.ROLE, role)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"중복 발주\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"));
    }

    @Test
    @DisplayName("지점이 본인 발주를 취소하면 200과 CANCELED, 취소 사유를 응답한다")
    void cancel_ok() throws Exception {
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-001")));

        when(salesOrderActivityService.record("SO-2026-0012", "BR003", SalesOrderStatus.CANCELED))
                .thenReturn(new SalesOrderActivity("SO-2026-0012", "BR003", SalesOrderStatus.CANCELED,
                        OffsetDateTime.parse("2026-12-09T15:00:00Z")));

        mockMvc.perform(post(URL + "/cancel", "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "BR003")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "중복 작성"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.canceledBy").value("BR003"))
                .andExpect(jsonPath("$.canceledAt").value("2026-12-10"))
                .andExpect(jsonPath("$.rejectedBy").doesNotExist())
                .andExpect(jsonPath("$.rejectedAt").doesNotExist())
                .andExpect(jsonPath("$.cancelReason").value("중복 작성"));
    }

    @ParameterizedTest
    @CsvSource({
            "BRANCH_MANAGER, WH-BR-001, false, 200, CANCELED",
            "BRANCH_STAFF, WH-BR-001, false, 403, FORBIDDEN",
            "BRANCH_MANAGER, WH-BR-002, false, 404, SALES_ORDER_NOT_FOUND",
            "BRANCH_MANAGER, WH-BR-001, true, 403, FORBIDDEN"
    })
    @DisplayName("다른 직원의 발주 취소는 지점장에게 자기 지점의 승인 대기 건만 허용한다")
    void cancel_anotherEmployeesOrder_checksRoleBranchAndStatus(
            String role, String branchCode, boolean approved, int expectedStatus, String expectedResult) throws Exception {
        SalesOrder order = orderTo("WH-BR-001");
        if (approved) {
            order.approve("HQ001", LocalDate.of(2026, 12, 8));
        }
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        mockMvc.perform(post(URL + "/cancel", "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", branchCode)
                        .header("X-Employee-Number", "BR999")
                        .header("X-User-Role", role)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath(expectedStatus == 200 ? "$.status" : "$.code").value(expectedResult));
    }

    @Test
    @DisplayName("취소 사유가 500자를 넘으면 400 VALIDATION_ERROR를 응답한다")
    void cancel_reasonTooLong_badRequest() throws Exception {
        mockMvc.perform(post(URL + "/cancel", "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "BR003")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"" + "가".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("본사가 창고를 지정해 가용 재고를 조회하면 200과 라인별 재고를 응답한다")
    void getAvailability_hq_ok() throws Exception {
        when(salesOrderRepository.findBySoNumber("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-001")));
        when(stockClient.findAvailability("WH-HQ-002", List.of("OIL-FLT-001")))
                .thenReturn(List.of(new StockAvailability("OIL-FLT-001", 5, 4, 1)));

        mockMvc.perform(get(URL + "/availability", "SO-2026-0012")
                        .param("warehouseCode", "WH-HQ-002")
                        .header("X-Tenancy-Type", "HQ")
                        .header("X-Tenancy-Code", "HQ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warehouseCode").value("WH-HQ-002"))
                .andExpect(jsonPath("$.asOf").isString())
                .andExpect(jsonPath("$.lines[0].sku").value("OIL-FLT-001"))
                .andExpect(jsonPath("$.lines[0].availableQuantity").value(1))
                .andExpect(jsonPath("$.lines[0].shortageQuantity").value(1));
    }

    @Test
    @DisplayName("지점이 가용 재고를 조회하면 403을 응답한다")
    void getAvailability_branch_forbidden() throws Exception {
        mockMvc.perform(get(URL + "/availability", "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("지점이 APPROVED 발주의 도착을 확인하면 200과 RECEIVED를 응답하고 재고를 옮긴다")
    void receive_ok() throws Exception {
        SalesOrder order = orderTo("WH-BR-001");
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        mockMvc.perform(post(URL + "/receive", "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "BR003"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"));

        verify(stockClient).shipReserved(any(), anyList(), eq("BR003"));
        verify(stockClient).increase(any(), eq("WH-BR-001"), anyList(), eq("BR003"));
    }

    @Test
    @DisplayName("APPROVED가 아닌 발주의 도착을 확인하면 409를 응답한다")
    void receive_notApproved_conflict() throws Exception {
        when(salesOrderRepository.findBySoNumber("SO-2026-0012"))
                .thenReturn(Optional.of(orderTo("WH-BR-001")));

        mockMvc.perform(post(URL + "/receive", "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "BR003"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    @DisplayName("라인별 도착 수량과 차이 사유를 보내면 200과 저장된 도착 정보를 응답한다")
    void receive_withDiscrepancy_ok() throws Exception {
        SalesOrder order = orderTo("WH-BR-001");
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        mockMvc.perform(post(URL + "/receive", "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "BR003")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"discrepancyReason":"MISSING","lines":[{"lineNo":1,"receivedQuantity":1}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.receivedBy").value("BR003"))
                .andExpect(jsonPath("$.discrepancyReasonCode").value("MISSING"))
                .andExpect(jsonPath("$.lines[0].receivedQuantity").value(1));
    }

    @Test
    @DisplayName("도착 수량이 음수면 400 VALIDATION_ERROR를 응답한다")
    void receive_negativeQuantity_badRequest() throws Exception {
        mockMvc.perform(post(URL + "/receive", "SO-2026-0012")
                        .header("X-Tenancy-Type", "BRANCH")
                        .header("X-Tenancy-Code", "WH-BR-001")
                        .header("X-Employee-Number", "BR003")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"lines":[{"lineNo":1,"receivedQuantity":-1}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
