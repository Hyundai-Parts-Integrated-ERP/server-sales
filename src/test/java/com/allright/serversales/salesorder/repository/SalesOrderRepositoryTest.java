package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 실제 PostgreSQL에서 쿼리를 실행하고, 넣은 데이터는 테스트가 끝나면 롤백함
@SpringBootTest
@Transactional
class SalesOrderRepositoryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    // 로컬 DB에 남은 데이터와 겹치지 않는 지점 코드
    private static final String BRANCH_A = "WH-TEST-A";
    private static final String BRANCH_B = "WH-TEST-B";

    @Autowired
    private SalesOrderRepository salesOrderRepository;

    @Autowired
    private EntityManager entityManager;

    private void save(int number, String toWarehouseCode, SalesOrderStatus status, LocalDate desiredDate) {
        SalesOrder order = SalesOrder.request("SO-TEST-" + number, "WH-HQ-001", toWarehouseCode,
                TODAY.minusDays(7), SalesOrderPriority.NORMAL, desiredDate,
                "BR003", null, "kpi-test-" + number, "hash");
        ReflectionTestUtils.setField(order, "status", status);
        salesOrderRepository.save(order);
    }

    @Test
    @DisplayName("KPI 집계는 지점 범위와 상태, 도착 희망일 조건을 지킨다")
    void countKpi_scopeStatusAndDesiredDate() {
        // 본사 집계는 기존 데이터를 포함하므로 늘어난 만큼만 비교함
        SalesOrderKpiCount before = salesOrderRepository.countKpi(null, TODAY);

        LocalDate yesterday = TODAY.minusDays(1);
        // 지점 A: 요청 1, 승인 3(지연 1)
        save(1, BRANCH_A, SalesOrderStatus.REQUESTED, yesterday);
        save(2, BRANCH_A, SalesOrderStatus.APPROVED, yesterday);
        save(3, BRANCH_A, SalesOrderStatus.APPROVED, TODAY);
        save(4, BRANCH_A, SalesOrderStatus.APPROVED, TODAY.plusDays(1));
        // 집계 대상이 아닌 상태
        save(5, BRANCH_A, SalesOrderStatus.RECEIVED, yesterday);
        save(6, BRANCH_A, SalesOrderStatus.REJECTED, yesterday);
        save(7, BRANCH_A, SalesOrderStatus.CANCELED, yesterday);
        // 지점 B: 요청 1, 승인 1(지연 1)
        save(8, BRANCH_B, SalesOrderStatus.REQUESTED, TODAY);
        save(9, BRANCH_B, SalesOrderStatus.APPROVED, yesterday);

        assertThat(salesOrderRepository.countKpi(BRANCH_A, TODAY))
                .isEqualTo(new SalesOrderKpiCount(1, 3, 1));
        assertThat(salesOrderRepository.countKpi(BRANCH_B, TODAY))
                .isEqualTo(new SalesOrderKpiCount(1, 1, 1));
        assertThat(salesOrderRepository.countKpi(null, TODAY))
                .isEqualTo(new SalesOrderKpiCount(
                        before.requestedCount() + 2,
                        before.approvedCount() + 4,
                        before.delayedCount() + 2));
        assertThat(salesOrderRepository.countKpi("WH-TEST-NONE", TODAY))
                .isEqualTo(new SalesOrderKpiCount(0, 0, 0));
    }

    @Test
    @DisplayName("다른 요청이 먼저 같은 발주를 바꿨으면 저장이 낙관적 락 예외로 실패한다")
    void save_staleVersion_throwsOptimisticLockException() {
        SalesOrder order = SalesOrder.request("SO-TEST-LOCK", "WH-HQ-001", BRANCH_A,
                TODAY, SalesOrderPriority.NORMAL, TODAY.plusDays(3),
                "BR003", null, "lock-test", "hash");
        salesOrderRepository.saveAndFlush(order);
        entityManager.clear();

        // 같은 발주를 읽은 뒤, 다른 트랜잭션이 먼저 반영한 상황을 SQL로 흉내냄
        SalesOrder loaded = salesOrderRepository.findById(order.getId()).orElseThrow();
        entityManager.createNativeQuery("update sales_orders set version = version + 1 where id = :id")
                .setParameter("id", order.getId())
                .executeUpdate();

        loaded.approve("HQ001", TODAY);

        assertThatThrownBy(() -> salesOrderRepository.saveAndFlush(loaded))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}
