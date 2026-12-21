package com.allright.serversales.salesorder.service;

import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.dto.SalesOrderActivityResponse;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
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
