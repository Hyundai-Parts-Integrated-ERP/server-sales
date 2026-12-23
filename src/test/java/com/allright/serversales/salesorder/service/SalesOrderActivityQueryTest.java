package com.allright.serversales.salesorder.service;

import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.salesorder.domain.RejectReason;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.response.SalesOrderActivityResponse;
import com.allright.serversales.salesorder.dto.request.SalesOrderCancelRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderRejectRequest;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest
@Transactional
class SalesOrderActivityQueryTest {

    private static final OffsetDateTime BASE_TIME = OffsetDateTime.parse("2026-12-21T15:30:00+09:00");

    @Autowired
    private SalesOrderActivityService activityService;

    @Autowired
    private SalesOrderRepository salesOrderRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SalesOrderService service;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("같은 사번의 활동을 시각과 이력 ID 내림차순으로 최대 5건 반환한다")
    void getRecentActivities_filtersEmployeeAndReturnsLatestFive() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String employee = "ACT-" + suffix;
        String otherEmployee = "OTHER-" + suffix;

        String oldest = insertActivity(suffix, 1, employee, BASE_TIME);
        String third = insertActivity(suffix, 2, employee, BASE_TIME.plusHours(3));
        String fifth = insertActivity(suffix, 3, employee, BASE_TIME.plusHours(1));
        String second = insertActivity(suffix, 4, employee, BASE_TIME.plusHours(4));
        String fourth = insertActivity(suffix, 5, employee, BASE_TIME.plusHours(2));
        String first = insertActivity(suffix, 6, employee, BASE_TIME.plusHours(4));
        String other = insertActivity(suffix, 7, otherEmployee, BASE_TIME.plusHours(5));

        var result = activityService.getRecentActivities(employee);

        assertThat(result).extracting(SalesOrderActivityResponse::orderNumber)
                .containsExactly(first, second, third, fourth, fifth)
                .doesNotContain(oldest, other);
        assertThat(result).extracting(SalesOrderActivityResponse::orderType, SalesOrderActivityResponse::action)
                .containsOnly(tuple("SO", "APPROVED"));
        assertThat(result.getFirst().occurredAt().toInstant()).isEqualTo(BASE_TIME.plusHours(4).toInstant());
    }

    @Test
    @DisplayName("처리 이력이 없는 사번은 빈 목록을 반환한다")
    void getRecentActivities_withoutHistory_returnsEmptyList() {
        assertThat(activityService.getRecentActivities("NONE-" + UUID.randomUUID().toString().substring(0, 8)))
                .isEmpty();
    }

    @Test
    @DisplayName("본사 거절 직후와 지점 상세 재조회에서 거절자와 거절일이 일치한다")
    void reject_matchesReloadedDetail() {
        String number = saveOrder();
        var response = service.reject(new Tenancy("HQ", "HQ"), "HQ002", "HQ_MANAGER", number,
                new SalesOrderRejectRequest(RejectReason.OUT_OF_STOCK, "재고 부족"));
        entityManager.flush();
        entityManager.clear();

        var detail = service.getDetail(new Tenancy("BRANCH", "WH-BR-001"), number);
        assertThat(detail.rejectedBy()).isEqualTo("HQ002");
        assertThat(detail.rejectedAt()).isNotNull();
        assertThat(detail.canceledBy()).isNull();
        assertThat(detail.canceledAt()).isNull();
        assertThat(detail).isEqualTo(response);
    }

    @Test
    @DisplayName("사유 없이 취소한 지점장의 사번과 취소일이 본사 상세 재조회에서도 유지된다")
    void cancel_matchesReloadedDetail() {
        String number = saveOrder();
        var response = service.cancel(new Tenancy("BRANCH", "WH-BR-001"), "BR005", "BRANCH_MANAGER",
                number, new SalesOrderCancelRequest(null));
        entityManager.flush();
        entityManager.clear();

        var detail = service.getDetail(new Tenancy("HQ", "HQ"), number);
        assertThat(detail.canceledBy()).isEqualTo("BR005");
        assertThat(detail.canceledAt()).isNotNull();
        assertThat(detail.rejectedBy()).isNull();
        assertThat(detail.rejectedAt()).isNull();
        assertThat(detail).isEqualTo(response);
    }

    @Test
    @DisplayName("과거 취소 발주에 요청 이력만 있으면 취소 사유는 유지하고 처리 정보는 비워 둔다")
    void getDetail_withoutCancellationHistory_keepsReasonOnly() {
        String number = saveOrder();
        salesOrderRepository.findBySoNumber(number).orElseThrow().cancel("중복 작성");
        entityManager.flush();
        entityManager.clear();

        var detail = service.getDetail(new Tenancy("HQ", "HQ"), number);
        assertThat(detail.cancelReason()).isEqualTo("중복 작성");
        assertThat(detail.canceledBy()).isNull();
        assertThat(detail.canceledAt()).isNull();
    }

    private String saveOrder() {
        String number = "SO-" + UUID.randomUUID().toString().substring(0, 8);
        var date = BASE_TIME.toLocalDate();
        SalesOrder order = SalesOrder.request(number, "WH-HQ-001", "WH-BR-001", date,
                SalesOrderPriority.NORMAL, date.plusDays(1), "BR003", null, number, "test-hash");
        order.addLine("OIL-FLT-001", "오일필터", 3200L, 2);
        salesOrderRepository.saveAndFlush(order);
        activityService.record(number, "BR003", SalesOrderStatus.REQUESTED);
        return number;
    }

    private String insertActivity(String suffix, int sequence, String employee, OffsetDateTime occurredAt) {
        String orderNumber = "SO-ACT-" + suffix + "-" + sequence;
        var date = occurredAt.toLocalDate();
        salesOrderRepository.saveAndFlush(SalesOrder.request(
                orderNumber, "WH-HQ-001", "WH-BR-001", date, SalesOrderPriority.NORMAL,
                date.plusDays(1), employee, null, orderNumber, "test-hash"));

        jdbcTemplate.update("""
                INSERT INTO sales_order_activities (order_number, employee_number, action, occurred_at)
                VALUES (?, ?, ?, ?)
                """, orderNumber, employee, "APPROVED", occurredAt);

        return orderNumber;
    }
}
