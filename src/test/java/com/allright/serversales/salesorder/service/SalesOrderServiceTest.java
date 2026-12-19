package com.allright.serversales.salesorder.service;

import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.global.exception.ErrorResponse;
import com.allright.serversales.global.response.PageQuery;
import com.allright.serversales.salesorder.client.ItemClient;
import com.allright.serversales.salesorder.client.ItemInfo;
import com.allright.serversales.salesorder.client.StockAvailability;
import com.allright.serversales.salesorder.client.StockClient;
import com.allright.serversales.salesorder.client.WarehouseClient;
import com.allright.serversales.salesorder.domain.DiscrepancyReason;
import com.allright.serversales.salesorder.domain.RejectReason;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderAvailabilityResponse;
import com.allright.serversales.salesorder.dto.SalesOrderCancelRequest;
import com.allright.serversales.salesorder.dto.SalesOrderCreateRequest;
import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import com.allright.serversales.salesorder.dto.SalesOrderKpiResponse;
import com.allright.serversales.salesorder.dto.SalesOrderReceiveRequest;
import com.allright.serversales.salesorder.dto.SalesOrderRejectRequest;
import com.allright.serversales.salesorder.dto.SalesOrderResponse;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCondition;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCriteria;
import com.allright.serversales.salesorder.dto.SalesOrderSort;
import com.allright.serversales.salesorder.event.SalesOrderApprovedEvent;
import com.allright.serversales.salesorder.event.SalesOrderReceivedWithDiscrepancyEvent;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SalesOrderServiceTest {

    @Mock
    private SalesOrderRepository salesOrderRepository;

    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-12-08T00:00:00Z"),
            ZoneId.of("Asia/Seoul"));

    @InjectMocks
    private SalesOrderService salesOrderService;

    private static final Tenancy BRANCH = new Tenancy("BRANCH", "WH-BR-001");

    @Mock
    private ItemClient itemClient;

    @Mock
    private WarehouseClient warehouseClient;

    @Mock
    private StockClient stockClient;

    @Mock
    private SalesOrderReceiptAttemptService receiptAttemptService;

    @BeforeEach
    void acceptReceiptAttempt() {
        lenient().when(receiptAttemptService.begin(anyString(), anyString(), anyString(), any(LocalDate.class)))
                .thenAnswer(invocation -> new SalesOrderReceiptAttemptService.Attempt(
                        invocation.getArgument(2), invocation.getArgument(3)));
    }

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private static final ItemInfo OIL_FILTER = new ItemInfo("OIL-FLT-001", "오일필터", "EA", 3200L, true);
    private static final ItemInfo AIR_FILTER = new ItemInfo("AIR-FLT-002", "에어필터", "EA", 4500L, true);
    private static final List<StockClient.StockLine> OIL_FILTER_2 = List.of(new StockClient.StockLine("OIL-FLT-001", 2));
    private static final LocalDate DESIRED_DATE = LocalDate.of(2026, 12, 15);
    private static final String EMPLOYEE_NUMBER = "BR003";

    private SalesOrderCreateRequest request(String sku, int quantity) {
        return new SalesOrderCreateRequest("테스트", DESIRED_DATE, null,
                List.of(new SalesOrderCreateRequest.Line(sku, quantity)));
    }

    private SalesOrderCreateRequest request(String sku, int quantity, SalesOrderPriority priority) {
        return new SalesOrderCreateRequest("테스트", DESIRED_DATE, priority,
                List.of(new SalesOrderCreateRequest.Line(sku, quantity)));
    }

    private SalesOrderCreateRequest requestWithDate(String sku, int quantity, LocalDate desiredDate) {
        return new SalesOrderCreateRequest("테스트", desiredDate, null,
                List.of(new SalesOrderCreateRequest.Line(sku, quantity)));
    }

    private void givenCreatable() {
        when(warehouseClient.findSupplyWarehouseCode("WH-BR-001")).thenReturn(Optional.of("WH-HQ-001"));
        when(itemClient.lookup(List.of("OIL-FLT-001"))).thenReturn(Map.of("OIL-FLT-001", OIL_FILTER));
        when(salesOrderRepository.nextNumberSequence()).thenReturn(1L);
        when(salesOrderRepository.save(any(SalesOrder.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("작성하면 REQUESTED 상태로 저장하고 SO 번호를 채번한다")
    void create_savesAsRequested() {
        when(warehouseClient.findSupplyWarehouseCode("WH-BR-001")).thenReturn(Optional.of("WH-HQ-001"));
        when(itemClient.lookup(List.of("OIL-FLT-001"))).thenReturn(Map.of("OIL-FLT-001", OIL_FILTER));
        when(salesOrderRepository.nextNumberSequence()).thenReturn(12L);
        when(salesOrderRepository.save(any(SalesOrder.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        SalesOrderResponse response = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-1",
                request("OIL-FLT-001", 2));

        assertThat(response.soNumber()).isEqualTo("SO-2026-0012");
        ArgumentCaptor<SalesOrder> capture = ArgumentCaptor.forClass(SalesOrder.class);
        verify(salesOrderRepository).save(capture.capture());
        assertThat(capture.getValue().getStatus()).isEqualTo(SalesOrderStatus.REQUESTED);
    }

    @Test
    @DisplayName("라인에 품목명과 단가를 스냅샷하고 총액을 계산한다")
    void create_snapshotsLinesAndSumsTotal() {
        when(warehouseClient.findSupplyWarehouseCode("WH-BR-001")).thenReturn(Optional.of("WH-HQ-001"));
        when(itemClient.lookup(List.of("OIL-FLT-001", "AIR-FLT-002")))
                .thenReturn(Map.of("OIL-FLT-001", OIL_FILTER, "AIR-FLT-002", AIR_FILTER));
        when(salesOrderRepository.nextNumberSequence()).thenReturn(1L);
        when(salesOrderRepository.save(any(SalesOrder.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        SalesOrderCreateRequest request = new SalesOrderCreateRequest("테스트", DESIRED_DATE, null, List.of(
                new SalesOrderCreateRequest.Line("OIL-FLT-001", 2),
                new SalesOrderCreateRequest.Line("AIR-FLT-002", 3)));

        SalesOrderResponse response = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-2", request);

        assertThat(response.totalAmount()).isEqualTo(19900L);
        assertThat(response.lines()).hasSize(2);
        assertThat(response.lines().get(0).name()).isEqualTo("오일필터");
        assertThat(response.lines().get(0).unitPrice()).isEqualTo(3200L);
        assertThat(response.lines().get(1).lineNo()).isEqualTo(2);
    }

    @Test
    @DisplayName("지점 소속이 아니면 작성할 수 없다")
    void create_notBranch_forbidden() {
        Tenancy hq = new Tenancy("HQ", "WH-HQ-001");
        assertThatThrownBy(() -> salesOrderService.create(hq, EMPLOYEE_NUMBER,"key-3", request("OIL-FLT-001", 1)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(CommonErrorCode.FORBIDDEN);

        verify(salesOrderRepository, never()).save(any(SalesOrder.class));
    }

    @Test
    @DisplayName("비활성 부품이 있으면 작성할 수 없다")
    void create_inactiveItem_rejected() {
        when(warehouseClient.findSupplyWarehouseCode("WH-BR-001")).thenReturn(Optional.of("WH-HQ-001"));
        when(itemClient.lookup(List.of("OIL-FLT-001"))).thenReturn(Map.of("OIL-FLT-001",
                new ItemInfo("OIL-FLT-001", "오일필터", "EA", 3200L, false)));

        assertThatThrownBy(() -> salesOrderService.create(BRANCH, EMPLOYEE_NUMBER, "key-9",
                request("OIL-FLT-001", 1)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.ITEM_NOT_FOUND);
                    assertThat(e.getErrors()).singleElement()
                            .satisfies(v -> assertThat(v.reason()).isEqualTo("비활성 부품입니다."));
                });

        verify(salesOrderRepository, never()).save(any(SalesOrder.class));
    }

    @Test
    @DisplayName("존재하지 않는 SKU가 있으면 작성할 수 없다")
    void create_unknownSku_rejected() {
        when(warehouseClient.findSupplyWarehouseCode("WH-BR-001")).thenReturn(Optional.of("WH-HQ-001"));
        assertThatThrownBy(() -> salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-4",
                request("NO-SUCH-SKU", 1)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.ITEM_NOT_FOUND);
                    assertThat(e.getErrors())
                            .extracting(ErrorResponse.FieldViolation::field)
                            .containsExactly("lines[0].sku");
                });

        verify(salesOrderRepository, never()).save(any(SalesOrder.class));
        verify(salesOrderRepository, never()).nextNumberSequence();
    }

    @Test
    @DisplayName("같은 Idempotency-Key와 같은 본문이면 이전 결과를 돌려준다")
    void create_sameKeySameBody_returnsPrevious() {
        SalesOrderCreateRequest request = request("OIL-FLT-001", 2);
        SalesOrder previous = SalesOrder.request(
                "SO-2026-0007", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, DESIRED_DATE, EMPLOYEE_NUMBER, "테스트", "key-5", request.sha256());
        previous.addLine("OIL-FLT-001", "오일필터", 3200L, 2);
        when(salesOrderRepository.findByIdempotencyKey("key-5")).thenReturn(Optional.of(previous));

        SalesOrderResponse response = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-5", request);

        assertThat(response.soNumber()).isEqualTo("SO-2026-0007");
        assertThat(response.totalAmount()).isEqualTo(6400L);
        verify(salesOrderRepository, never()).save(any(SalesOrder.class));
    }

    @Test
    @DisplayName("같은 Idempotency-Key에 다른 본문이면 409로 거부한다")
    void create_sameKeyDifferentBody_conflict() {
        SalesOrder previous = SalesOrder.request(
                "SO-2026-0007", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, DESIRED_DATE, EMPLOYEE_NUMBER, "테스트", "key-6",
                request("OIL-FLT-001", 2).sha256());
        when(salesOrderRepository.findByIdempotencyKey("key-6")).thenReturn(Optional.of(previous));

        assertThatThrownBy(() -> salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-6",
                request("OIL-FLT-001", 5)))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.IDEMPOTENCY_KEY_REUSED));
        verify(salesOrderRepository, never()).save(any(SalesOrder.class));
    }

    @Test
    @DisplayName("출고 창고는 지점의 담당 창고로 정한다")
    void create_usesSupplyWarehouseOfBranch() {
        when(warehouseClient.findSupplyWarehouseCode("WH-BR-001")).thenReturn(Optional.of("WH-HQ-002"));
        when(itemClient.lookup(List.of("OIL-FLT-001"))).thenReturn(Map.of("OIL-FLT-001", OIL_FILTER));
        when(salesOrderRepository.nextNumberSequence()).thenReturn(1L);
        when(salesOrderRepository.save(any(SalesOrder.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        SalesOrderResponse response = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-7",
                request("OIL-FLT-001", 1));

        assertThat(response.fromWarehouseCode()).isEqualTo("WH-HQ-002");
        assertThat(response.toWarehouseCode()).isEqualTo("WH-BR-001");
    }

    @Test
    @DisplayName("지점의 담당 창고가 없으면 작성할 수 없다")
    void create_noSupplyWarehouse_rejected() {
        assertThatThrownBy(() -> salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-8", request("OIL-FLT-001", 1)))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.SUPPLY_WAREHOUSE_NOT_FOUND));

        verify(salesOrderRepository, never()).save(any(SalesOrder.class));
    }

    @Test
    @DisplayName("없는 SO 번호는 조회할 수 없다")
    void getDetail_unknownNumber_notFound() {
        when(salesOrderRepository.findBySoNumber("SO-2026-9999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> salesOrderService.getDetail(BRANCH, "SO-2026-9999"))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));
    }

    @Test
    @DisplayName("본사는 어느 지점의 발주든 상세를 조회한다")
    void getDetail_hq_canReadAny() {
        Tenancy hq = Tenancy.of("HQ", "WH-HQ-001");
        SalesOrder order = SalesOrder.request(
                "SO-2026-0012",
                "WH-HQ-001",
                "WH-BR-002",
                LocalDate.of(2026, 12, 8),
                SalesOrderPriority.NORMAL,
                DESIRED_DATE,
                EMPLOYEE_NUMBER,
                "메모",
                "key-1",
                "hash");
        order.addLine("OIL-FLT-001", "오일필터", 3200L, 2);
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        SalesOrderResponse response = salesOrderService.getDetail(hq, "SO-2026-0012");

        assertThat(response.toWarehouseCode()).isEqualTo("WH-BR-002");
        assertThat(response.totalAmount()).isEqualTo(6400L);
        assertThat(response.lines()).hasSize(1);
    }

    @Test
    @DisplayName("다른 지점의 발주는 없는 발주처럼 404로 응답한다")
    void getDetail_otherBranch_notFound() {
        SalesOrder order = SalesOrder.request("SO-2026-0012",
                "WH-HQ-001",
                "WH-BR-002",
                LocalDate.of(2026, 12, 8),
                SalesOrderPriority.NORMAL,
                DESIRED_DATE,
                EMPLOYEE_NUMBER,
                "테스트",
                "key-1",
                "hash");
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.getDetail(BRANCH, "SO-2026-0012"))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));
    }

    @Test
    @DisplayName("긴급도를 생략하면 NORMAL로 저장한다")
    void create_priorityOmitted_defaultsToNormal() {
        givenCreatable();

        SalesOrderResponse response = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-9",
                request("OIL-FLT-001", 1, null));

        assertThat(response.priority()).isEqualTo("NORMAL");
    }

    @Test
    @DisplayName("긴급도를 URGENT로 지정하면 그대로 저장한다")
    void create_urgentPriority_isKept() {
        givenCreatable();

        SalesOrderResponse response = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-10",
                request("OIL-FLT-001", 1, SalesOrderPriority.URGENT));

        assertThat(response.priority()).isEqualTo("URGENT");
    }

    @Test
    @DisplayName("도착 희망일을 저장하고 응답한다")
    void create_desiredDate_isReflected() {
        givenCreatable();

        SalesOrderResponse response = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-11",
                request("OIL-FLT-001", 1));

        assertThat(response.desiredDate()).isEqualTo(DESIRED_DATE);
    }

    @Test
    @DisplayName("고유 SKU가 51개면 발주를 저장하기 전에 거절한다")
    void create_fiftyOneDistinctSkus_rejected() {
        List<SalesOrderCreateRequest.Line> lines = IntStream.rangeClosed(1, 51)
                .mapToObj(i -> new SalesOrderCreateRequest.Line("SKU-" + i, 1)).toList();

        assertThatThrownBy(() -> salesOrderService.create(BRANCH, EMPLOYEE_NUMBER, "key-51",
                new SalesOrderCreateRequest(null, DESIRED_DATE, null, lines)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.VALIDATION_ERROR);
                    assertThat(e.getErrors()).extracting(ErrorResponse.FieldViolation::field)
                            .containsExactly("lines");
                });
        verifyNoInteractions(warehouseClient, itemClient);
        verify(salesOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("발주가 51줄이어도 고유 SKU가 50개면 저장한다")
    void create_fiftyDistinctSkusWithDuplicateLine_allowed() {
        List<SalesOrderCreateRequest.Line> lines = IntStream.range(0, 51)
                .mapToObj(i -> new SalesOrderCreateRequest.Line("SKU-" + i % 50, 1)).toList();
        when(warehouseClient.findSupplyWarehouseCode("WH-BR-001")).thenReturn(Optional.of("WH-HQ-001"));
        when(itemClient.lookup(anyList())).thenAnswer(invocation -> {
            List<String> skus = invocation.getArgument(0);
            return skus.stream().collect(Collectors.toMap(
                    sku -> sku, sku -> new ItemInfo(sku, sku, "EA", 100L, true)));
        });
        when(salesOrderRepository.nextNumberSequence()).thenReturn(1L);
        when(salesOrderRepository.save(any(SalesOrder.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SalesOrderResponse response = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER, "key-50",
                new SalesOrderCreateRequest(null, DESIRED_DATE, null, lines));

        assertThat(response.lines()).hasSize(51);
    }

    @Test
    @DisplayName("도착 희망일이 오늘 이전이거나 60일 후보다 늦으면 작성할 수 없다")
    void create_desiredDateOutOfRange_rejected() {
        LocalDate today = LocalDate.of(2026, 12, 8);

        assertThatThrownBy(() -> salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-12",
                requestWithDate("OIL-FLT-001", 1, today.minusDays(1))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.VALIDATION_ERROR);
                    assertThat(e.getErrors())
                            .extracting(ErrorResponse.FieldViolation::field)
                            .containsExactly("desiredDate");
                });

        assertThatThrownBy(() -> salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-13",
                requestWithDate("OIL-FLT-001", 1, today.plusDays(61))))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.VALIDATION_ERROR));

        verify(salesOrderRepository, never()).save(any(SalesOrder.class));
    }

    @Test
    @DisplayName("도착 희망일이 오늘이거나 60일 후면 작성할 수 있다")
    void create_desiredDateBoundaries_allowed() {
        givenCreatable();
        LocalDate today = LocalDate.of(2026, 12, 8);

        SalesOrderResponse onToday = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-14",
                requestWithDate("OIL-FLT-001", 1, today));
        SalesOrderResponse onLastDay = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER,"key-15",
                requestWithDate("OIL-FLT-001", 1, today.plusDays(60)));

        assertThat(onToday.desiredDate()).isEqualTo(today);
        assertThat(onLastDay.desiredDate()).isEqualTo(LocalDate.of(2027, 2, 6));
    }

    @Test
    @DisplayName("요청자는 사원번호 헤더 값으로 저장한다")
    void create_requestedBy_isEmployeeNumber() {
        givenCreatable();

        SalesOrderResponse response = salesOrderService.create(BRANCH, EMPLOYEE_NUMBER, "key-16",
                request("OIL-FLT-001", 1));

        assertThat(response.requestedBy()).isEqualTo(EMPLOYEE_NUMBER);
    }

    @Test
    @DisplayName("상세 조회 응답에 긴급도, 희망일, 요청자가 포함된다")
    void getDetail_includesPriorityDesiredDateRequestedBy() {
        SalesOrder order = SalesOrder.request("SO-2026-0012", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 12, 8), SalesOrderPriority.URGENT, DESIRED_DATE, EMPLOYEE_NUMBER,
                "메모", "key-1", "hash");
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        SalesOrderResponse response = salesOrderService.getDetail(BRANCH, "SO-2026-0012");

        assertThat(response.priority()).isEqualTo("URGENT");
        assertThat(response.desiredDate()).isEqualTo(DESIRED_DATE);
        assertThat(response.requestedBy()).isEqualTo(EMPLOYEE_NUMBER);
    }

    @Test
    @DisplayName("같은 키로 만들어진 발주가 다른 지점의 것이면 이전 결과를 돌려주지 않고 409로 거절한다")
    void create_sameKeyOtherBranch_conflict() {
        SalesOrderCreateRequest request = request("OIL-FLT-001", 2);
        SalesOrder previous = SalesOrder.request("SO-2026-0007", "WH-HQ-001", "WH-BR-002",
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, DESIRED_DATE, "BR009",
                "테스트", "key-17", request.sha256());
        when(salesOrderRepository.findByIdempotencyKey("key-17")).thenReturn(Optional.of(previous));

        assertThatThrownBy(() -> salesOrderService.create(BRANCH, EMPLOYEE_NUMBER, "key-17", request))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.IDEMPOTENCY_KEY_REUSED));
        verify(salesOrderRepository, never()).save(any(SalesOrder.class));
    }

    private SalesOrderSearchCondition condition(String branchCode, LocalDate from, LocalDate to) {
        return new SalesOrderSearchCondition(null, null, branchCode, null, null, null, from, to);
    }

    @Test
    @DisplayName("지점 목록은 자기 지점, 취소·거절 제외, 최근 90일로 조회한다")
    void search_branch_defaultCriteria() {
        when(salesOrderRepository.search(any(), any())).thenReturn(Page.empty(PageRequest.of(0, 20)));

        salesOrderService.search(BRANCH, condition("WH-BR-002", null, null),
                SalesOrderSort.parse(null), PageQuery.of(0, 20));

        ArgumentCaptor<SalesOrderSearchCriteria> captor =
                ArgumentCaptor.forClass(SalesOrderSearchCriteria.class);
        verify(salesOrderRepository).search(captor.capture(), any());
        assertThat(captor.getValue().toWarehouseCode()).isEqualTo("WH-BR-001");
        assertThat(captor.getValue().statuses()).containsExactly(
                SalesOrderStatus.REQUESTED, SalesOrderStatus.APPROVED, SalesOrderStatus.RECEIVED);
        assertThat(captor.getValue().from()).isEqualTo(LocalDate.of(2026, 9, 9));
        assertThat(captor.getValue().to()).isEqualTo(LocalDate.of(2026, 12, 8));
    }

    @Test
    @DisplayName("희망일이 지난 APPROVED 발주는 지연으로 표시한다")
    void search_overdueApproved_delayed() {
        SalesOrder order = SalesOrder.request("SO-2026-0001", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 12, 1), SalesOrderPriority.NORMAL, LocalDate.of(2026, 12, 7),
                EMPLOYEE_NUMBER, null, "key-1", "hash");
        ReflectionTestUtils.setField(order, "status", SalesOrderStatus.APPROVED);
        when(salesOrderRepository.search(any(), any()))
                .thenReturn(new PageImpl<>(List.of(order), PageRequest.of(0, 20), 1));

        var response = salesOrderService.search(BRANCH, condition(null, null, null),
                SalesOrderSort.parse(null), PageQuery.of(0, 20));

        assertThat(response.content().getFirst().delayed()).isTrue();
    }

    @Test
    @DisplayName("조회 기간이 365일을 넘으면 PERIOD_TOO_LONG이다")
    void search_periodTooLong() {
        SalesOrderSearchCondition condition =
                condition(null, LocalDate.of(2025, 12, 8), LocalDate.of(2026, 12, 8));

        assertThatThrownBy(() -> salesOrderService.search(BRANCH, condition,
                SalesOrderSort.parse(null), PageQuery.of(0, 20)))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.PERIOD_TOO_LONG));
    }

    @Test
    @DisplayName("지점 KPI는 자기 지점만 집계하고 진행 중 건수는 요청과 승인의 합이며 종료 상태 건수를 그대로 담는다")
    void getKpi_branch_ownScopeAndActiveSum() {
        when(salesOrderRepository.countKpi("WH-BR-001", LocalDate.of(2026, 12, 8)))
                .thenReturn(new SalesOrderKpiCount(1, 2, 1, 7, 4, 5));

        SalesOrderKpiResponse response = salesOrderService.getKpi(BRANCH);

        assertThat(response).isEqualTo(new SalesOrderKpiResponse(3, 1, 2, 1, 7, 4, 5));
    }

    @Test
    @DisplayName("본사 KPI는 전체 지점을 집계한다")
    void getKpi_hq_allBranches() {
        when(salesOrderRepository.countKpi(null, LocalDate.of(2026, 12, 8)))
                .thenReturn(new SalesOrderKpiCount(4, 5, 0, 0, 0, 0));

        SalesOrderKpiResponse response = salesOrderService.getKpi(new Tenancy("HQ", "HQ"));

        assertThat(response.activeCount()).isEqualTo(9);
    }

    @Test
    @DisplayName("내부 KPI는 요청한 지점 창고만 집계한다")
    void getBranchKpi_countsRequestedBranchOnly() {
        when(salesOrderRepository.countKpi("WH-BR-001", LocalDate.of(2026, 12, 8)))
                .thenReturn(new SalesOrderKpiCount(1, 2, 1, 7, 4, 5));

        SalesOrderKpiResponse response = salesOrderService.getBranchKpi("WH-BR-001");

        assertThat(response).isEqualTo(new SalesOrderKpiResponse(3, 1, 2, 1, 7, 4, 5));
    }

    private static final Tenancy HQ = new Tenancy("HQ", "HQ");

    private SalesOrder requestedOrder() {
        SalesOrder order = SalesOrder.request("SO-2026-0012", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, DESIRED_DATE,
                EMPLOYEE_NUMBER, "메모", "key-1", "hash");
        order.addLine("OIL-FLT-001", "오일필터", 3200L, 2);
        return order;
    }

    @Test
    @DisplayName("승인하면 도착 지점 출고 알림용 승인 이벤트를 발행한다")
    void approve_publishesApprovedEvent() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        salesOrderService.approve(HQ, "HQ002", "SO-2026-0012");

        ArgumentCaptor<SalesOrderApprovedEvent> event = ArgumentCaptor.forClass(SalesOrderApprovedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().soNumber()).isEqualTo("SO-2026-0012");
        assertThat(event.getValue().toWarehouseCode()).isEqualTo("WH-BR-001");
        assertThat(event.getValue().approvedBy()).isEqualTo("HQ002");
        assertThat(event.getValue().traceId()).isNotBlank();
    }

    @Test
    @DisplayName("승인하면 재고를 예약하고 승인자와 승인일을 남긴다")
    void approve_reservesStockAndApproves() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        SalesOrderResponse response = salesOrderService.approve(HQ, "HQ002", "SO-2026-0012");

        verify(stockClient).reserve(order, "HQ002");
        assertThat(response.status()).isEqualTo("APPROVED");
        assertThat(response.approvedBy()).isEqualTo("HQ002");
        assertThat(response.approvedAt()).isEqualTo(LocalDate.of(2026, 12, 8));
    }

    @Test
    @DisplayName("재고가 부족하면 REQUESTED 상태로 남는다")
    void approve_insufficientStock_keepsRequested() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        doThrow(new BusinessException(SalesOrderErrorCode.INSUFFICIENT_STOCK))
                .when(stockClient).reserve(order, "HQ002");

        assertThatThrownBy(() -> salesOrderService.approve(HQ, "HQ002", "SO-2026-0012"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.INSUFFICIENT_STOCK));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.REQUESTED);
        assertThat(order.getApprovedBy()).isNull();
        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("지점은 발주를 승인할 수 없다")
    void approve_branch_forbidden() {
        assertThatThrownBy(() -> salesOrderService.approve(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.FORBIDDEN));

        verifyNoInteractions(salesOrderRepository, stockClient);
    }

    @Test
    @DisplayName("이미 승인한 발주는 재고를 다시 예약하지 않고 거부한다")
    void approve_alreadyApproved_rejected() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.approve(HQ, "HQ002", "SO-2026-0012"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.INVALID_STATUS_TRANSITION));

        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("거절하면 REJECTED로 바꾸고 사유를 저장해 응답한다")
    void reject_savesReason() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        SalesOrderResponse response = salesOrderService.reject(HQ, "SO-2026-0012",
                new SalesOrderRejectRequest(RejectReason.OUT_OF_STOCK, "본사 재고 없음"));

        assertThat(response.status()).isEqualTo("REJECTED");
        assertThat(response.rejectReasonCode()).isEqualTo("OUT_OF_STOCK");
        assertThat(response.rejectMemo()).isEqualTo("본사 재고 없음");
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("사유가 OTHER인데 메모가 비어 있으면 거절할 수 없다")
    void reject_otherWithoutMemo_validationError() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.reject(HQ, "SO-2026-0012",
                new SalesOrderRejectRequest(RejectReason.OTHER, " ")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.VALIDATION_ERROR));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.REQUESTED);
    }

    @Test
    @DisplayName("이미 승인한 발주는 거절할 수 없다")
    void reject_alreadyApproved_rejected() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.reject(HQ, "SO-2026-0012",
                new SalesOrderRejectRequest(RejectReason.OUT_OF_STOCK, null)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.INVALID_STATUS_TRANSITION));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
        assertThat(order.getRejectReasonCode()).isNull();
    }

    @Test
    @DisplayName("지점은 발주를 거절할 수 없다")
    void reject_branch_forbidden() {
        assertThatThrownBy(() -> salesOrderService.reject(BRANCH, "SO-2026-0012",
                new SalesOrderRejectRequest(RejectReason.OUT_OF_STOCK, null)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.FORBIDDEN));

        verifyNoInteractions(salesOrderRepository, stockClient);
    }

    @Test
    @DisplayName("지점이 본인이 작성한 REQUESTED 발주를 취소하면 CANCELED로 바꾸고 사유를 저장한다")
    void cancel_branchOwnRequested_canceled() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        SalesOrderResponse response = salesOrderService.cancel(BRANCH, EMPLOYEE_NUMBER, null, "SO-2026-0012",
                new SalesOrderCancelRequest("중복 작성"));

        assertThat(response.status()).isEqualTo("CANCELED");
        assertThat(response.cancelReason()).isEqualTo("중복 작성");
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("지점은 다른 사람이 작성한 발주를 취소할 수 없다")
    void cancel_branchOthersOrder_forbidden() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.cancel(BRANCH, "BR999", null, "SO-2026-0012",
                new SalesOrderCancelRequest("사유")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.FORBIDDEN));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.REQUESTED);
    }

    @Test
    @DisplayName("지점은 승인된 발주를 취소할 수 없다")
    void cancel_branchApproved_forbidden() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.cancel(BRANCH, EMPLOYEE_NUMBER, null, "SO-2026-0012",
                new SalesOrderCancelRequest("사유")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.FORBIDDEN));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("다른 지점의 발주는 존재하지 않는 것으로 본다")
    void cancel_otherBranch_notFound() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.cancel(new Tenancy("BRANCH", "WH-BR-002"),
                EMPLOYEE_NUMBER, "BRANCH_MANAGER", "SO-2026-0012", new SalesOrderCancelRequest("사유")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.REQUESTED);
    }

    @Test
    @DisplayName("본사는 REQUESTED 발주를 사유와 함께 취소할 수 있다")
    void cancel_hqRequested_canceled() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        SalesOrderResponse response = salesOrderService.cancel(HQ, "HQ001", "HQ_MANAGER", "SO-2026-0012",
                new SalesOrderCancelRequest("지점 요청"));

        assertThat(response.status()).isEqualTo("CANCELED");
        assertThat(response.cancelReason()).isEqualTo("지점 요청");
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("본사가 사유 없이 취소하면 VALIDATION_ERROR이고 상태는 그대로다")
    void cancel_hqWithoutReason_validationError() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.cancel(HQ, "HQ001", "HQ_MANAGER", "SO-2026-0012",
                new SalesOrderCancelRequest(" ")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.VALIDATION_ERROR));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.REQUESTED);
    }

    @Test
    @DisplayName("본사가 APPROVED 발주를 취소하면 예약을 해제하고 CANCELED로 바꾼다")
    void cancel_hqApproved_releasesReservation() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        SalesOrderResponse response = salesOrderService.cancel(HQ, "HQ002", "HQ_MANAGER", "SO-2026-0012",
                new SalesOrderCancelRequest("재고 오류"));

        assertThat(response.status()).isEqualTo("CANCELED");
        verify(stockClient).release(order, "HQ002");
    }

    @Test
    @DisplayName("예약 해제에 실패하면 APPROVED 상태를 유지한다")
    void cancel_releaseFails_keepsApproved() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));
        doThrow(new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE))
                .when(stockClient).release(order, "HQ002");

        assertThatThrownBy(() -> salesOrderService.cancel(HQ, "HQ002", "HQ_MANAGER", "SO-2026-0012",
                new SalesOrderCancelRequest("재고 오류")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
    }

    @Test
    @DisplayName("본사도 이미 거절한 발주는 취소할 수 없다")
    void cancel_hqRejected_invalidStatusTransition() {
        SalesOrder order = requestedOrder();
        order.reject(RejectReason.OUT_OF_STOCK, null);
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.cancel(HQ, "HQ001", "HQ_MANAGER", "SO-2026-0012",
                new SalesOrderCancelRequest("사유")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.INVALID_STATUS_TRANSITION));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.REJECTED);
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("지점이 이미 취소한 본인 발주를 다시 취소하면 상태 전이 오류다")
    void cancel_branchAlreadyCanceled_invalidStatusTransition() {
        SalesOrder order = requestedOrder();
        order.cancel("먼저 취소");
        when(salesOrderRepository.findBySoNumberForUpdate("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.cancel(BRANCH, EMPLOYEE_NUMBER, null, "SO-2026-0012",
                new SalesOrderCancelRequest("사유")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.INVALID_STATUS_TRANSITION));

        assertThat(order.getCancelReason()).isEqualTo("먼저 취소");
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("창고를 지정하지 않으면 발주의 출고 창고 기준으로 라인별 재고를 돌려준다")
    void getAvailability_defaultWarehouse_returnsLineStocks() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        when(stockClient.findAvailability("WH-HQ-001", List.of("OIL-FLT-001")))
                .thenReturn(List.of(new StockAvailability("OIL-FLT-001", 245, 5, 240)));

        SalesOrderAvailabilityResponse response =
                salesOrderService.getAvailability(HQ, "SO-2026-0012", null);

        assertThat(response.warehouseCode()).isEqualTo("WH-HQ-001");
        assertThat(response.lines()).hasSize(1);
        SalesOrderAvailabilityResponse.Line line = response.lines().get(0);
        assertThat(line.lineNo()).isEqualTo(1);
        assertThat(line.sku()).isEqualTo("OIL-FLT-001");
        assertThat(line.requestedQuantity()).isEqualTo(2);
        assertThat(line.currentQuantity()).isEqualTo(245);
        assertThat(line.reservedQuantity()).isEqualTo(5);
        assertThat(line.availableQuantity()).isEqualTo(240);
    }

    @Test
    @DisplayName("가용 재고가 요청 수량보다 적으면 모자란 수량과 조회 시각을 돌려준다")
    void getAvailability_shortage_returnsShortageQuantityAndAsOf() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        when(stockClient.findAvailability("WH-HQ-001", List.of("OIL-FLT-001")))
                .thenReturn(List.of(new StockAvailability("OIL-FLT-001", 5, 4, 1)));

        SalesOrderAvailabilityResponse response =
                salesOrderService.getAvailability(HQ, "SO-2026-0012", null);

        assertThat(response.lines().get(0).shortageQuantity()).isEqualTo(1);
        assertThat(response.asOf()).isEqualTo(OffsetDateTime.parse("2026-12-08T09:00:00+09:00"));
    }

    @Test
    @DisplayName("같은 SKU의 가용 재고를 앞줄부터 적용해 줄별 부족 수량을 돌려준다")
    void getAvailability_duplicateSku_calculatesShortageInLineOrder() {
        SalesOrder order = SalesOrder.request("SO-2026-0012", "WH-HQ-001", "WH-BR-001",
                LocalDate.of(2026, 12, 8), SalesOrderPriority.NORMAL, DESIRED_DATE,
                EMPLOYEE_NUMBER, "메모", "key-1", "hash");
        order.addLine("OIL-FLT-001", "오일필터", 3200L, 3);
        order.addLine("OIL-FLT-001", "오일필터", 3200L, 3);
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        when(stockClient.findAvailability("WH-HQ-001", List.of("OIL-FLT-001")))
                .thenReturn(List.of(new StockAvailability("OIL-FLT-001", 8, 3, 5)));

        SalesOrderAvailabilityResponse response =
                salesOrderService.getAvailability(HQ, "SO-2026-0012", null);

        assertThat(response.lines()).extracting(SalesOrderAvailabilityResponse.Line::lineNo)
                .containsExactly(1, 2);
        assertThat(response.lines()).extracting(SalesOrderAvailabilityResponse.Line::availableQuantity)
                .containsExactly(5, 5);
        assertThat(response.lines()).extracting(SalesOrderAvailabilityResponse.Line::shortageQuantity)
                .containsExactly(0, 1);
    }

    @Test
    @DisplayName("기존 발주의 고유 SKU가 50개를 넘으면 재고 조회를 나눈다")
    void getAvailability_legacyOrderWithOverFiftySkus_fetchesInBatches() {
        SalesOrder order = requestedOrder();
        IntStream.rangeClosed(1, 50).forEach(i -> order.addLine("SKU-" + i, "부품", 100L, 1));
        List<String> skus = order.getLines().stream().map(line -> line.getSku()).toList();
        List<String> firstBatch = skus.subList(0, 50);
        String lastSku = skus.getLast();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        when(stockClient.findAvailability("WH-HQ-001", firstBatch))
                .thenReturn(firstBatch.stream().map(sku -> new StockAvailability(sku, 5, 0, 5)).toList());
        when(stockClient.findAvailability("WH-HQ-001", List.of(lastSku)))
                .thenReturn(List.of(new StockAvailability(lastSku, 0, 0, 0)));

        SalesOrderAvailabilityResponse response =
                salesOrderService.getAvailability(HQ, "SO-2026-0012", null);

        assertThat(response.lines()).extracting(SalesOrderAvailabilityResponse.Line::sku)
                .containsExactlyElementsOf(skus);
        assertThat(response.lines().getLast().shortageQuantity()).isEqualTo(1);
    }

    @Test
    @DisplayName("가용 재고가 충분하면 모자란 수량은 0이다")
    void getAvailability_enoughStock_shortageIsZero() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        when(stockClient.findAvailability("WH-HQ-001", List.of("OIL-FLT-001")))
                .thenReturn(List.of(new StockAvailability("OIL-FLT-001", 245, 5, 240)));

        SalesOrderAvailabilityResponse response =
                salesOrderService.getAvailability(HQ, "SO-2026-0012", null);

        assertThat(response.lines().get(0).shortageQuantity()).isZero();
    }

    @Test
    @DisplayName("창고를 지정하면 그 창고 기준으로 조회한다")
    void getAvailability_withWarehouse_usesGivenWarehouse() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        when(stockClient.findAvailability("WH-HQ-002", List.of("OIL-FLT-001")))
                .thenReturn(List.of(new StockAvailability("OIL-FLT-001", 30, 0, 30)));

        SalesOrderAvailabilityResponse response =
                salesOrderService.getAvailability(HQ, "SO-2026-0012", "WH-HQ-002");

        assertThat(response.warehouseCode()).isEqualTo("WH-HQ-002");
        assertThat(response.lines().get(0).availableQuantity()).isEqualTo(30);
        verify(stockClient, never()).findAvailability(eq("WH-HQ-001"), anyList());
    }

    @Test
    @DisplayName("지점은 가용 재고를 조회할 수 없다")
    void getAvailability_branch_forbidden() {
        assertThatThrownBy(() -> salesOrderService.getAvailability(BRANCH, "SO-2026-0012", null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.FORBIDDEN));

        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("Inventory 응답에 라인의 SKU가 빠져 있으면 연동 오류로 처리한다")
    void getAvailability_missingSku_upstreamUnavailable() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        when(stockClient.findAvailability("WH-HQ-001", List.of("OIL-FLT-001")))
                .thenReturn(List.of());

        assertThatThrownBy(() -> salesOrderService.getAvailability(HQ, "SO-2026-0012", null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
    }

    // 동작 1의 코드에 404 처리가 이미 있어 처음부터 통과하는 테스트임
    @Test
    @DisplayName("없는 발주는 404로 응답하고 Inventory를 호출하지 않는다")
    void getAvailability_notFound() {
        when(salesOrderRepository.findBySoNumber("SO-2026-9999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> salesOrderService.getAvailability(HQ, "SO-2026-9999", null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));

        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("도착을 확인하면 확인한 날짜(오늘)를 저장한다")
    void receive_branchApproved_savesReceivedAt() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 1));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012", null);

        assertThat(order.getReceivedAt()).isEqualTo(LocalDate.of(2026, 12, 8));
    }

    @Test
    @DisplayName("지점이 APPROVED 발주의 도착을 확인하면 RECEIVED로 바꾼다")
    void receive_branchApproved_received() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        SalesOrderResponse response = salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012", null);

        assertThat(response.status()).isEqualTo("RECEIVED");
        // 출고 창고 차감이 먼저, 지점 증가가 나중이어야 함
        InOrder inOrder = inOrder(stockClient);
        inOrder.verify(stockClient).shipReserved(order, OIL_FILTER_2, EMPLOYEE_NUMBER);
        inOrder.verify(stockClient).increase(order, "WH-BR-001", OIL_FILTER_2, EMPLOYEE_NUMBER);
    }

    @Test
    @DisplayName("지점 재고 증가에 실패하면 APPROVED 상태를 유지한다")
    void receive_increaseFails_keepsApproved() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        doThrow(new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE))
                .when(stockClient).increase(order, "WH-BR-001", OIL_FILTER_2, EMPLOYEE_NUMBER);

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012", null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
    }

    @Test
    @DisplayName("출고 창고 차감에 실패하면 APPROVED 상태를 유지한다")
    void receive_shipReservedFails_keepsApproved() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        doThrow(new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE))
                .when(stockClient).shipReserved(order, OIL_FILTER_2, EMPLOYEE_NUMBER);

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012", null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
    }

    @Test
    @DisplayName("본사는 도착을 확인할 수 없다")
    void receive_hq_forbidden() {
        SalesOrder order = requestedOrder();
        order.approve("HQ001", LocalDate.of(2026, 12, 8));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.receive(HQ, "HQ001", "SO-2026-0012", null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.FORBIDDEN));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
    }

    @Test
    @DisplayName("APPROVED가 아닌 발주는 도착을 확인할 수 없다")
    void receive_notApproved_invalidStatusTransition() {
        SalesOrder order = requestedOrder();
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012", null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.INVALID_STATUS_TRANSITION));

        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.REQUESTED);
    }

    // ---------- 도착 수량 차이 ----------

    private SalesOrder approvedTwoLineOrder() {
        SalesOrder order = requestedOrder();
        order.addLine("AIR-FLT-002", "에어필터", 4500L, 3);
        order.approve("HQ001", LocalDate.of(2026, 12, 5));
        when(salesOrderRepository.findBySoNumber("SO-2026-0012")).thenReturn(Optional.of(order));
        return order;
    }

    private SalesOrderReceiveRequest receiveRequest(DiscrepancyReason reason, String memo, int oil, int air) {
        return new SalesOrderReceiveRequest(null, null, reason, memo, List.of(
                new SalesOrderReceiveRequest.Line(1, oil), new SalesOrderReceiveRequest.Line(2, air)));
    }

    @Test
    @DisplayName("일부만 받으면 받은 수량만 옮기고 남은 예약을 풀며, 라인별 수량과 사유를 저장하고 차이 이벤트를 발행한다")
    void receive_partial_movesReceivedAndReleasesRest() {
        SalesOrder order = approvedTwoLineOrder();

        SalesOrderResponse response = salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012",
                receiveRequest(DiscrepancyReason.DAMAGED, "박스 파손", 2, 1));

        List<StockClient.StockLine> shipped = List.of(
                new StockClient.StockLine("OIL-FLT-001", 2), new StockClient.StockLine("AIR-FLT-002", 1));
        InOrder inOrder = inOrder(stockClient);
        inOrder.verify(stockClient).shipReserved(order, shipped, EMPLOYEE_NUMBER);
        inOrder.verify(stockClient).releaseRemaining(order,
                List.of(new StockClient.StockLine("AIR-FLT-002", 2)), EMPLOYEE_NUMBER);
        inOrder.verify(stockClient).increase(order, "WH-BR-001", shipped, EMPLOYEE_NUMBER);

        assertThat(response.status()).isEqualTo("RECEIVED");
        assertThat(response.receivedBy()).isEqualTo(EMPLOYEE_NUMBER);
        assertThat(response.receivingWarehouseCode()).isEqualTo("WH-BR-001");
        assertThat(response.discrepancyReasonCode()).isEqualTo("DAMAGED");
        assertThat(response.receiveMemo()).isEqualTo("박스 파손");
        assertThat(response.lines()).extracting(SalesOrderResponse.Line::receivedQuantity).containsExactly(2, 1);

        ArgumentCaptor<SalesOrderReceivedWithDiscrepancyEvent> event =
                ArgumentCaptor.forClass(SalesOrderReceivedWithDiscrepancyEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().soNumber()).isEqualTo("SO-2026-0012");
        assertThat(event.getValue().reason()).isEqualTo(DiscrepancyReason.DAMAGED);
    }

    @Test
    @DisplayName("모든 라인을 0으로 받으면 재고는 옮기지 않고 예약만 푼다")
    void receive_allZero_onlyReleases() {
        SalesOrder order = approvedTwoLineOrder();

        salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012",
                receiveRequest(DiscrepancyReason.MISSING, null, 0, 0));

        verify(stockClient).releaseRemaining(order, List.of(
                new StockClient.StockLine("OIL-FLT-001", 2), new StockClient.StockLine("AIR-FLT-002", 3)),
                EMPLOYEE_NUMBER);
        verify(stockClient, never()).shipReserved(any(), anyList(), anyString());
        verify(stockClient, never()).increase(any(), anyString(), anyList(), anyString());
        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.RECEIVED);
    }

    @Test
    @DisplayName("승인 수량대로 받으면 예약 해제와 차이 알림이 없고 사유도 저장하지 않는다")
    void receive_noDiscrepancy_noReleaseNoEvent() {
        SalesOrder order = approvedTwoLineOrder();

        salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012",
                receiveRequest(DiscrepancyReason.DAMAGED, "무시됨", 2, 3));

        verify(stockClient, never()).releaseRemaining(any(), anyList(), anyString());
        verify(eventPublisher, never()).publishEvent(any(SalesOrderReceivedWithDiscrepancyEvent.class));
        assertThat(order.getDiscrepancyReasonCode()).isNull();
        assertThat(order.getReceiveMemo()).isNull();
    }

    @Test
    @DisplayName("수량 차이가 있는데 사유가 없으면 DISCREPANCY_REASON_REQUIRED이고 재고를 건드리지 않는다")
    void receive_discrepancyWithoutReason_rejected() {
        SalesOrder order = approvedTwoLineOrder();

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012",
                receiveRequest(null, null, 2, 1)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.DISCREPANCY_REASON_REQUIRED));

        verifyNoInteractions(stockClient);
        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
    }

    @Test
    @DisplayName("기타 사유에 메모가 없으면 VALIDATION_ERROR이다")
    void receive_otherWithoutMemo_rejected() {
        approvedTwoLineOrder();

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012",
                receiveRequest(DiscrepancyReason.OTHER, " ", 2, 1)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.VALIDATION_ERROR);
                    assertThat(e.getErrors()).extracting(ErrorResponse.FieldViolation::field).containsExactly("memo");
                });
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("도착 수량이 승인 수량보다 많으면 QUANTITY_EXCEEDS_APPROVED이다")
    void receive_exceedsApproved_rejected() {
        approvedTwoLineOrder();

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012",
                receiveRequest(null, null, 2, 4)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(SalesOrderErrorCode.QUANTITY_EXCEEDS_APPROVED);
                    assertThat(e.getErrors()).extracting(ErrorResponse.FieldViolation::field)
                            .containsExactly("lines[1].receivedQuantity");
                });
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("승인된 라인 중 하나라도 빠지면 VALIDATION_ERROR이다")
    void receive_missingLine_rejected() {
        approvedTwoLineOrder();
        SalesOrderReceiveRequest onlyFirst = new SalesOrderReceiveRequest(null, null, null, null,
                List.of(new SalesOrderReceiveRequest.Line(1, 2)));

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012", onlyFirst))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.VALIDATION_ERROR);
                    assertThat(e.getErrors()).extracting(ErrorResponse.FieldViolation::field).containsExactly("lines");
                });
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("도착일이 승인일보다 이르면 VALIDATION_ERROR이다")
    void receive_beforeApprovedAt_rejected() {
        approvedTwoLineOrder();
        SalesOrderReceiveRequest early = new SalesOrderReceiveRequest(null, LocalDate.of(2026, 12, 4), null, null,
                List.of(new SalesOrderReceiveRequest.Line(1, 2), new SalesOrderReceiveRequest.Line(2, 3)));

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012", early))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrors()).extracting(ErrorResponse.FieldViolation::field)
                                .containsExactly("receivedDate"));
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("다른 지점 창고를 수신 창고로 지정하면 VALIDATION_ERROR이다")
    void receive_otherBranchWarehouse_rejected() {
        approvedTwoLineOrder();
        SalesOrderReceiveRequest other = new SalesOrderReceiveRequest("WH-BR-002", null, null, null,
                List.of(new SalesOrderReceiveRequest.Line(1, 2), new SalesOrderReceiveRequest.Line(2, 3)));

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012", other))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrors()).extracting(ErrorResponse.FieldViolation::field)
                                .containsExactly("receivingWarehouseCode"));
        verifyNoInteractions(stockClient);
    }

    @Test
    @DisplayName("이미 도착 확인된 발주는 ALREADY_RECEIVED이다")
    void receive_alreadyReceived_rejected() {
        SalesOrder order = approvedTwoLineOrder();
        order.receive(LocalDate.of(2026, 12, 7));

        assertThatThrownBy(() -> salesOrderService.receive(BRANCH, EMPLOYEE_NUMBER, "SO-2026-0012", null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(SalesOrderErrorCode.ALREADY_RECEIVED));
        verifyNoInteractions(stockClient);
    }
}
