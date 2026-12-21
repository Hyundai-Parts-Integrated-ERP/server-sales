package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import com.allright.serversales.salesorder.dto.SalesOrderReceivedSummary;
import com.allright.serversales.salesorder.dto.SalesOrderStatusCount;
import com.allright.serversales.salesorder.dto.response.SalesOrderSummaryResponse;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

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
    @DisplayName("서로 다른 지점은 같은 발주 요청 키를 사용할 수 있다")
    void save_sameIdempotencyKeyInDifferentBranches_allowed() {
        String key = "test-shared-branch-key";
        SalesOrder first = SalesOrder.request("SO-TEST-KEY-A", "WH-HQ-001", BRANCH_A,
                TODAY, SalesOrderPriority.NORMAL, TODAY, "BR001", null, key, "hash");
        SalesOrder second = SalesOrder.request("SO-TEST-KEY-B", "WH-HQ-001", BRANCH_B,
                TODAY, SalesOrderPriority.NORMAL, TODAY, "BR002", null, key, "hash");

        salesOrderRepository.saveAndFlush(first);
        salesOrderRepository.saveAndFlush(second);

        assertThat(first.getId()).isNotEqualTo(second.getId());
    }

    @Test
    @DisplayName("KPI 집계는 지점 범위와 상태, 도착 희망일 조건을 지키고 종료 상태 건수를 센다")
    void countKpi_scopeStatusAndDesiredDate() {
        // 본사 집계는 기존 데이터를 포함하므로 늘어난 만큼만 비교함
        SalesOrderKpiCount before = salesOrderRepository.countKpi(null, TODAY);

        LocalDate yesterday = TODAY.minusDays(1);
        // 지점 A: 요청 1, 승인 3(지연 1)
        save(1, BRANCH_A, SalesOrderStatus.REQUESTED, yesterday);
        save(2, BRANCH_A, SalesOrderStatus.APPROVED, yesterday);
        save(3, BRANCH_A, SalesOrderStatus.APPROVED, TODAY);
        save(4, BRANCH_A, SalesOrderStatus.APPROVED, TODAY.plusDays(1));
        // 종료 상태: 입고 2, 거절 1, 취소 1. 희망일이 지나도 지연으로 세지 않음
        save(5, BRANCH_A, SalesOrderStatus.RECEIVED, yesterday);
        save(6, BRANCH_A, SalesOrderStatus.REJECTED, yesterday);
        save(7, BRANCH_A, SalesOrderStatus.CANCELED, yesterday);
        save(10, BRANCH_A, SalesOrderStatus.RECEIVED, TODAY);
        // 지점 B: 요청 1, 승인 1(지연 1), 취소 1
        save(8, BRANCH_B, SalesOrderStatus.REQUESTED, TODAY);
        save(9, BRANCH_B, SalesOrderStatus.APPROVED, yesterday);
        save(11, BRANCH_B, SalesOrderStatus.CANCELED, TODAY);

        assertThat(salesOrderRepository.countKpi(BRANCH_A, TODAY))
                .isEqualTo(new SalesOrderKpiCount(1, 3, 1, 2, 1, 1));
        assertThat(salesOrderRepository.countKpi(BRANCH_B, TODAY))
                .isEqualTo(new SalesOrderKpiCount(1, 1, 1, 0, 1, 0));
        assertThat(salesOrderRepository.countKpi(null, TODAY))
                .isEqualTo(new SalesOrderKpiCount(
                        before.requestedCount() + 2,
                        before.approvedCount() + 4,
                        before.delayedCount() + 2,
                        before.receivedCount() + 2,
                        before.canceledCount() + 2,
                        before.rejectedCount() + 1));
        assertThat(salesOrderRepository.countKpi("WH-TEST-NONE", TODAY))
                .isEqualTo(new SalesOrderKpiCount(0, 0, 0, 0, 0, 0));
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

    @Test
    @DisplayName("상태별 최신 목록은 요청일이 늦은 순서로 7건만 가져온다")
    void findTop7ByStatus_latestFirstAndLimited() {
        // 로컬 DB에 남은 데이터보다 항상 가장 최신이 되도록 먼 미래 날짜를 씀
        LocalDate base = LocalDate.of(2099, 1, 1);
        for (int day = 0; day < 8; day++) {
            SalesOrder order = SalesOrder.request("SO-TEST-T" + day, "WH-HQ-001", BRANCH_A,
                    base.plusDays(day), SalesOrderPriority.NORMAL, base.plusDays(day + 3),
                    "BR003", null, "top7-test-" + day, "hash");
            salesOrderRepository.save(order);
        }
        // 상태가 다른 발주는 더 최신이어도 섞이지 않아야 함
        SalesOrder approved = SalesOrder.request("SO-TEST-T8", "WH-HQ-001", BRANCH_A,
                base.plusDays(9), SalesOrderPriority.NORMAL, base.plusDays(12),
                "BR003", null, "top7-test-8", "hash");
        ReflectionTestUtils.setField(approved, "status", SalesOrderStatus.APPROVED);
        salesOrderRepository.save(approved);

        List<SalesOrder> result =
                salesOrderRepository.findTop7ByStatusOrderByRequestedAtDescIdDesc(SalesOrderStatus.REQUESTED);

        assertThat(result).extracting(SalesOrder::getSoNumber)
                .containsExactly("SO-TEST-T7", "SO-TEST-T6", "SO-TEST-T5", "SO-TEST-T4",
                        "SO-TEST-T3", "SO-TEST-T2", "SO-TEST-T1");
    }

    @Test
    @DisplayName("입고 대기 목록은 APPROVED만 승인일이 늦은 순서로 가져온다")
    void findTop7ByStatusApproved_orderedByApprovedAt() {
        // 로컬 DB에 남은 데이터보다 항상 가장 최신이 되도록 먼 미래 날짜를 씀
        LocalDate base = LocalDate.of(2099, 1, 1);
        // 저장 순서와 승인일 순서를 다르게 해서 정렬 기준이 승인일임을 확인함
        for (int day : new int[]{2, 3, 1}) {
            SalesOrder order = SalesOrder.request("SO-TEST-A" + day, "WH-HQ-001", BRANCH_A,
                    TODAY, SalesOrderPriority.NORMAL, TODAY.plusDays(3),
                    "BR003", null, "approved-top7-" + day, "hash");
            order.approve("HQ001", base.plusDays(day));
            salesOrderRepository.save(order);
        }

        List<SalesOrder> result =
                salesOrderRepository.findTop7ByStatusOrderByApprovedAtDescIdDesc(SalesOrderStatus.APPROVED);

        // 로컬 DB의 기존 APPROVED 발주가 뒤에 올 수 있어 앞 3건만 비교함
        assertThat(result).extracting(SalesOrder::getSoNumber)
                .startsWith("SO-TEST-A3", "SO-TEST-A2", "SO-TEST-A1");
    }

    @Test
    @DisplayName("지연 목록은 도착 희망일이 오늘보다 이전인 APPROVED만 가장 오래 지난 순서로 가져온다")
    void findTop7ByStatusApprovedAndDesiredDateBefore_oldestFirst() {
        // 로컬 DB의 기존 지연 발주보다 항상 먼저 오도록 아주 오래된 날짜를 씀
        LocalDate base = LocalDate.of(1999, 1, 1);
        // 저장 순서와 희망일 순서를 다르게 해서 정렬 기준이 희망일임을 확인함
        for (int day : new int[]{3, 1, 2}) {
            saveApproved("SO-TEST-D" + day, base.plusDays(day));
        }
        // 오늘이 희망일이면 아직 지연이 아님
        saveApproved("SO-TEST-DTODAY", TODAY);

        List<SalesOrder> result = salesOrderRepository
                .findTop7ByStatusAndDesiredDateBeforeOrderByDesiredDateAscIdDesc(SalesOrderStatus.APPROVED, TODAY);

        assertThat(result).extracting(SalesOrder::getSoNumber)
                .startsWith("SO-TEST-D1", "SO-TEST-D2", "SO-TEST-D3")
                .doesNotContain("SO-TEST-DTODAY");
    }

    @Test
    @DisplayName("기간 입고 집계는 지점, RECEIVED 상태, 도착 확인일 범위(양 끝 포함)를 지키고 공급가액을 더한다")
    void sumReceived_scopeStatusAndPeriod() {
        // 지점 A 기간 안: 2 x 10000 = 20000, 1 x 5000 = 5000. 시작일과 종료일은 포함
        saveReceived("SO-TEST-R1", BRANCH_A, LocalDate.of(2026, 12, 1), 10000, 2);
        saveReceived("SO-TEST-R2", BRANCH_A, LocalDate.of(2026, 12, 8), 5000, 1);
        // 기간 밖
        saveReceived("SO-TEST-R3", BRANCH_A, LocalDate.of(2026, 11, 30), 7000, 1);
        saveReceived("SO-TEST-R4", BRANCH_A, LocalDate.of(2026, 12, 9), 7000, 1);
        // 아직 입고 전
        saveApproved("SO-TEST-R5", TODAY);
        // 다른 지점
        saveReceived("SO-TEST-R6", BRANCH_B, LocalDate.of(2026, 12, 5), 9000, 1);

        assertThat(salesOrderRepository.sumReceived(BRANCH_A, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8)))
                .isEqualTo(new SalesOrderReceivedSummary(2, 25000));
        assertThat(salesOrderRepository.sumReceived("WH-TEST-NONE", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8)))
                .isEqualTo(new SalesOrderReceivedSummary(0, 0));
    }

    @Test
    @DisplayName("부분 입고는 실제 수령량만 합산하고 발주당 한 건, 전량 미수령은 제외한다")
    void sumReceived_partialAndZeroReceipts() {
        SalesOrder partial = newReceiptOrder("SO-TEST-PARTIAL");
        partial.addLine("OIL-FLT-001", "오일 필터", 3200L, 3);
        partial.addLine("AIR-FLT-002", "에어 필터", 1500L, 2);
        partial.addLine("BOLT-001", "볼트", 300L, 10);
        partial.receive("BR003", BRANCH_A, TODAY, Map.of(1, 2, 2, 1, 3, 0), null, null);
        salesOrderRepository.save(partial);

        SalesOrder missed = newReceiptOrder("SO-TEST-MISSED");
        missed.addLine("OIL-FLT-001", "오일 필터", 3200L, 3);
        missed.receive("BR003", BRANCH_A, TODAY, Map.of(1, 0), null, null);
        salesOrderRepository.save(missed);

        assertThat(salesOrderRepository.sumReceived(BRANCH_A, TODAY, TODAY))
                .isEqualTo(new SalesOrderReceivedSummary(1, 7900));
    }

    @Test
    @DisplayName("수령량 기록 이전 입고 완료 발주는 기존 발주 수량으로 집계한다")
    void sumReceived_legacyReceiptsUseOrderedQuantity() {
        SalesOrder legacy = newReceiptOrder("SO-TEST-LEGACY");
        legacy.addLine("OIL-FLT-001", "오일 필터", 3200L, 3);
        legacy.receive(TODAY);
        ReflectionTestUtils.setField(legacy.getLines().getFirst(), "receivedQuantity", null);
        salesOrderRepository.save(legacy);

        assertThat(salesOrderRepository.sumReceived(BRANCH_A, TODAY, TODAY))
                .isEqualTo(new SalesOrderReceivedSummary(1, 9600));
    }

    private SalesOrder newReceiptOrder(String soNumber) {
        SalesOrder order = SalesOrder.request(soNumber, "WH-HQ-001", BRANCH_A,
                TODAY.minusDays(7), SalesOrderPriority.NORMAL, TODAY,
                "BR003", null, "key-" + soNumber, "hash");
        order.approve("HQ001", TODAY.minusDays(6));
        return order;
    }

    @Test
    @DisplayName("상태별 건수는 요청일 범위(양 끝 포함) 안의 발주만 상태마다 묶어 센다")
    void countByStatus_groupsByStatusInPeriod() {
        // 로컬 DB의 기존 데이터와 겹치지 않도록 아주 오래된 날짜를 씀
        LocalDate base = LocalDate.of(1999, 1, 1);
        // 기간은 base ~ base+2. 시작일과 종료일은 포함
        saveRequested("SO-TEST-C1", base, SalesOrderStatus.REQUESTED);
        saveRequested("SO-TEST-C2", base.plusDays(2), SalesOrderStatus.REQUESTED);
        saveRequested("SO-TEST-C3", base.plusDays(1), SalesOrderStatus.APPROVED);
        saveRequested("SO-TEST-C4", base.plusDays(2), SalesOrderStatus.CANCELED);
        // 기간 밖
        saveRequested("SO-TEST-C5", base.minusDays(1), SalesOrderStatus.REQUESTED);
        saveRequested("SO-TEST-C6", base.plusDays(3), SalesOrderStatus.APPROVED);

        // 건수가 없는 상태(REJECTED, RECEIVED)는 행이 나오지 않음. 0 채우기는 Service가 함
        assertThat(salesOrderRepository.countByStatus(base, base.plusDays(2)))
                .containsExactlyInAnyOrder(
                        new SalesOrderStatusCount(SalesOrderStatus.REQUESTED, 2),
                        new SalesOrderStatusCount(SalesOrderStatus.APPROVED, 1),
                        new SalesOrderStatusCount(SalesOrderStatus.CANCELED, 1));
    }

    @Test
    @DisplayName("목록 항목은 첫 번째 라인의 품목명과 총액, 승인일, 입고일을 담는다")
    void summaryResponse_firstLineNameAmountAndDates() {
        SalesOrder order = SalesOrder.request("SO-TEST-NAME", "WH-HQ-001", BRANCH_A,
                TODAY.minusDays(3), SalesOrderPriority.NORMAL, TODAY.plusDays(3),
                "BR003", null, "name-test", "hash");
        order.addLine("OIL-FLT-001", "오일필터", 3200L, 2);
        order.addLine("AIR-FLT-002", "에어필터", 4500L, 1);
        order.approve("HQ001", TODAY.minusDays(2));
        order.receive(TODAY);
        salesOrderRepository.save(order);
        // @Formula 값은 DB에서 다시 읽을 때 채워지므로 영속성 컨텍스트를 비움
        entityManager.flush();
        entityManager.clear();

        SalesOrder found = salesOrderRepository.findBySoNumber("SO-TEST-NAME").orElseThrow();
        SalesOrderSummaryResponse response = SalesOrderSummaryResponse.from(found, TODAY);

        assertThat(response.name()).isEqualTo("오일필터");
        assertThat(response.totalAmount()).isEqualTo(3200L * 2 + 4500L);
        assertThat(response.approvedAt()).isEqualTo(TODAY.minusDays(2));
        assertThat(response.receivedAt()).isEqualTo(TODAY);
    }

    private void saveRequested(String soNumber, LocalDate requestedAt, SalesOrderStatus status) {
        SalesOrder order = SalesOrder.request(soNumber, "WH-HQ-001", BRANCH_A,
                requestedAt, SalesOrderPriority.NORMAL, requestedAt.plusDays(3),
                "BR003", null, "key-" + soNumber, "hash");
        ReflectionTestUtils.setField(order, "status", status);
        salesOrderRepository.save(order);
    }

    private void saveReceived(String soNumber, String toWarehouseCode, LocalDate receivedAt,
                              long unitPrice, int quantity) {
        SalesOrder order = SalesOrder.request(soNumber, "WH-HQ-001", toWarehouseCode,
                TODAY.minusDays(7), SalesOrderPriority.NORMAL, TODAY,
                "BR003", null, "key-" + soNumber, "hash");
        order.addLine("OIL-FLT-001", "오일 필터", unitPrice, quantity);
        order.approve("HQ001", TODAY.minusDays(6));
        order.receive(receivedAt);
        salesOrderRepository.save(order);
    }

    private void saveApproved(String soNumber, LocalDate desiredDate) {
        SalesOrder order = SalesOrder.request(soNumber, "WH-HQ-001", BRANCH_A,
                TODAY.minusDays(7), SalesOrderPriority.NORMAL, desiredDate,
                "BR003", null, "key-" + soNumber, "hash");
        order.approve("HQ001", TODAY.minusDays(6));
        salesOrderRepository.save(order);
    }
}
