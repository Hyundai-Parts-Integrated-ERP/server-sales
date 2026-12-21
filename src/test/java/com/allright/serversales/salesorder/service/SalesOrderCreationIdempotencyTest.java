package com.allright.serversales.salesorder.service;

import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.salesorder.client.ItemClient;
import com.allright.serversales.salesorder.client.ItemInfo;
import com.allright.serversales.salesorder.client.WarehouseClient;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.dto.response.SalesOrderActivityResponse;
import com.allright.serversales.salesorder.dto.request.SalesOrderCreateRequest;
import com.allright.serversales.salesorder.dto.response.SalesOrderResponse;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SpringBootTest
class SalesOrderCreationIdempotencyTest {

    private static final Tenancy BRANCH_A = new Tenancy("BRANCH", "WH-BR-TEST-A");
    private static final Tenancy BRANCH_B = new Tenancy("BRANCH", "WH-BR-TEST-B");
    private static final String SKU = "SKU-1";

    @Autowired
    private SalesOrderService service;

    @Autowired
    private SalesOrderRepository repository;

    @Autowired
    private SalesOrderActivityService activityService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @MockitoBean
    private WarehouseClient warehouseClient;

    @MockitoBean
    private ItemClient itemClient;

    private String key;
    private LocalDate desiredDate;

    @BeforeEach
    void setUp() {
        key = "test-idempotency-" + UUID.randomUUID();
        desiredDate = LocalDate.now(clock).plusDays(1);
        when(warehouseClient.findSupplyWarehouseCode(anyString())).thenReturn(Optional.of("WH-HQ-001"));
        when(itemClient.lookup(any())).thenReturn(Map.of(SKU, new ItemInfo(SKU, "부품", "EA", 100L, true)));
    }

    @AfterEach
    void deleteFixtures() {
        for (Tenancy branch : List.of(BRANCH_A, BRANCH_B)) {
            repository.findByToWarehouseCodeAndIdempotencyKey(branch.code(), key)
                    .ifPresent(order -> {
                        jdbcTemplate.update("DELETE FROM sales_order_activities WHERE order_number = ?",
                                order.getSoNumber());
                        repository.deleteById(order.getId());
                    });
        }
    }

    @Test
    @DisplayName("발주 요청을 성공하면 최초 요청자의 활동을 기록하고 동일 요청 재시도는 이력을 추가하지 않는다")
    void create_successAndReplay_recordsOneRequestedActivity() {
        String requester = "ACT-" + UUID.randomUUID().toString().substring(0, 8);
        String retrier = "ACT-" + UUID.randomUUID().toString().substring(0, 8);
        var request = request(desiredDate, SalesOrderPriority.NORMAL);
        var before = clock.instant().minusMillis(1);

        var created = service.create(BRANCH_A, requester, key, request);
        var replayed = service.create(BRANCH_A, retrier, key, request);
        var after = clock.instant().plusMillis(1);

        assertThat(replayed.soNumber()).isEqualTo(created.soNumber());
        assertThat(activityService.getRecentActivities(requester)).singleElement().satisfies(activity -> {
            assertThat(activity.orderType()).isEqualTo("SO");
            assertThat(activity.orderNumber()).isEqualTo(created.soNumber());
            assertThat(activity.action()).isEqualTo("REQUESTED");
            assertThat(activity.occurredAt().toInstant()).isBetween(before, after);
        });
        assertThat(activityService.getRecentActivities(retrier))
                .extracting(SalesOrderActivityResponse::orderNumber)
                .doesNotContain(created.soNumber());
    }

    @Test
    @DisplayName("서로 다른 지점의 같은 키는 각각 저장하고 각 지점의 발주로 재시도한다")
    void create_sameKeyInDifferentBranches_isIndependent() {
        var request = request(desiredDate, SalesOrderPriority.NORMAL);
        var first = create(BRANCH_A, request);
        var second = create(BRANCH_B, request);

        assertThat(first.soNumber()).isNotEqualTo(second.soNumber());
        assertThat(create(BRANCH_A, request).soNumber()).isEqualTo(first.soNumber());
        assertThat(create(BRANCH_B, request).soNumber()).isEqualTo(second.soNumber());
    }

    @Test
    @DisplayName("도착 희망일이나 긴급도가 다르면 같은 지점의 동일 키를 거절한다")
    void create_sameKeyWithDifferentDateOrPriority_conflicts() {
        create(BRANCH_A, request(desiredDate, SalesOrderPriority.NORMAL));

        assertConflict(request(desiredDate.plusDays(1), SalesOrderPriority.NORMAL));
        assertConflict(request(desiredDate, SalesOrderPriority.URGENT));
    }

    @Test
    @DisplayName("기존 형식의 해시로 저장된 발주도 같은 내용으로 다시 불러온다")
    void create_legacyFingerprint_returnsSavedOrder() throws Exception {
        var request = new SalesOrderCreateRequest(null, desiredDate, SalesOrderPriority.NORMAL,
                List.of(new SalesOrderCreateRequest.Line(SKU, 2)));
        String legacyHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(request.toString().getBytes(StandardCharsets.UTF_8)));
        String soNumber = "SO-TEST-" + UUID.randomUUID().toString().substring(0, 12);
        SalesOrder order = SalesOrder.request(soNumber, "WH-HQ-001", BRANCH_A.code(),
                LocalDate.now(clock), SalesOrderPriority.NORMAL, desiredDate, "BR001", request.note(), key, legacyHash);
        order.addLine(SKU, "부품", 100L, 2);
        repository.saveAndFlush(order);

        assertThat(create(BRANCH_A, request).soNumber()).isEqualTo(soNumber);
        assertConflict(new SalesOrderCreateRequest(null, desiredDate, SalesOrderPriority.URGENT, request.lines()));
        assertConflict(new SalesOrderCreateRequest("null", desiredDate, SalesOrderPriority.NORMAL, request.lines()));
    }

    @Test
    @DisplayName("같은 지점과 키의 동일 요청이 겹치면 둘 다 같은 발주를 반환한다")
    void create_concurrentIdenticalRequests_returnSameOrder() throws Exception {
        waitUntilBothRequestsReachLookup();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> create(BRANCH_A, request(desiredDate, SalesOrderPriority.NORMAL)));
            var second = executor.submit(() -> create(BRANCH_A, request(desiredDate, SalesOrderPriority.NORMAL)));

            assertThat(first.get(10, TimeUnit.SECONDS).soNumber())
                    .isEqualTo(second.get(10, TimeUnit.SECONDS).soNumber());
        }
    }

    @Test
    @DisplayName("같은 지점과 키의 서로 다른 요청이 겹치면 한 건만 저장하고 다른 요청은 409로 거절한다")
    void create_concurrentDifferentRequests_onlyOneWins() throws Exception {
        waitUntilBothRequestsReachLookup();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var normal = executor.submit(() -> create(BRANCH_A, request(desiredDate, SalesOrderPriority.NORMAL)));
            var urgent = executor.submit(() -> create(BRANCH_A, request(desiredDate, SalesOrderPriority.URGENT)));
            int accepted = 0;
            for (var result : List.of(normal, urgent)) {
                try {
                    var response = result.get(10, TimeUnit.SECONDS);
                    assertThat(repository.findByToWarehouseCodeAndIdempotencyKey(BRANCH_A.code(), key)
                            .orElseThrow().getSoNumber()).isEqualTo(response.soNumber());
                    accepted++;
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOfSatisfying(BusinessException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo(SalesOrderErrorCode.IDEMPOTENCY_KEY_REUSED));
                }
            }
            assertThat(accepted).isEqualTo(1);
        }
    }

    private void waitUntilBothRequestsReachLookup() {
        var arrived = new CountDownLatch(2);
        when(itemClient.lookup(any())).thenAnswer(invocation -> {
            arrived.countDown();
            assertThat(arrived.await(5, TimeUnit.SECONDS)).isTrue();
            return Map.of(SKU, new ItemInfo(SKU, "부품", "EA", 100L, true));
        });
    }

    private SalesOrderCreateRequest request(LocalDate date, SalesOrderPriority priority) {
        return new SalesOrderCreateRequest("테스트", date, priority, List.of(new SalesOrderCreateRequest.Line(SKU, 2)));
    }

    private SalesOrderResponse create(Tenancy branch, SalesOrderCreateRequest request) {
        return service.create(branch, "BR001", key, request);
    }

    private void assertConflict(SalesOrderCreateRequest request) {
        assertThatThrownBy(() -> create(BRANCH_A, request))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(SalesOrderErrorCode.IDEMPOTENCY_KEY_REUSED));
    }
}
