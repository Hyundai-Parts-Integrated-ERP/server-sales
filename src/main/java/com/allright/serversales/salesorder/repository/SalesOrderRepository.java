package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import com.allright.serversales.salesorder.dto.SalesOrderReceivedSummary;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCriteria;
import com.allright.serversales.salesorder.dto.SalesOrderStatusCount;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SalesOrderRepository
        extends JpaRepository<SalesOrder, Long>, JpaSpecificationExecutor<SalesOrder> {

    @Query(value = "SELECT nextval('sales_order_no_seq')", nativeQuery = true)
    long nextNumberSequence();

    @EntityGraph(attributePaths = "lines")
    Optional<SalesOrder> findByToWarehouseCodeAndIdempotencyKey(String toWarehouseCode, String idempotencyKey);

    Optional<SalesOrder> findBySoNumber(String soNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from SalesOrder o where o.soNumber = :soNumber")
    Optional<SalesOrder> findBySoNumberForUpdate(@Param("soNumber") String soNumber);

    // 요청일이 같으면 나중에 만든 발주가 먼저 오도록 id로 한 번 더 정렬함
    List<SalesOrder> findTop7ByStatusOrderByRequestedAtDescIdDesc(SalesOrderStatus status);

    // 입고 대기는 승인된 시점부터 기다리므로 승인일 기준으로 정렬함
    List<SalesOrder> findTop7ByStatusOrderByApprovedAtDescIdDesc(SalesOrderStatus status);

    // 희망일이 오늘이면 아직 지연이 아니라 Before(미만)를 쓰고, 가장 오래 지난 건을 먼저 보여줌
    List<SalesOrder> findTop7ByStatusAndDesiredDateBeforeOrderByDesiredDateAscIdDesc(
            SalesOrderStatus status, LocalDate today);

    @Query("""
                select new com.allright.serversales.salesorder.dto.SalesOrderKpiCount(
                    count(case when o.status = com.allright.serversales.salesorder.domain.SalesOrderStatus.REQUESTED then 1 end),
                    count(case when o.status = com.allright.serversales.salesorder.domain.SalesOrderStatus.APPROVED then 1 end),
                    count(case when o.status = com.allright.serversales.salesorder.domain.SalesOrderStatus.APPROVED
                                and o.desiredDate < :today then 1 end),
                    count(case when o.status = com.allright.serversales.salesorder.domain.SalesOrderStatus.RECEIVED then 1 end),
                    count(case when o.status = com.allright.serversales.salesorder.domain.SalesOrderStatus.CANCELED then 1 end),
                    count(case when o.status = com.allright.serversales.salesorder.domain.SalesOrderStatus.REJECTED then 1 end))
                from SalesOrder o
                where :toWarehouseCode is null or o.toWarehouseCode = :toWarehouseCode
            """)
    SalesOrderKpiCount countKpi(@Param("toWarehouseCode") String toWarehouseCode,
                                @Param("today") LocalDate today);

    // 수령량 기록 이전에 입고 완료된 라인은 기존 발주 수량으로 집계함
    @Query("""
                select new com.allright.serversales.salesorder.dto.SalesOrderReceivedSummary(
                    count(distinct o.id),
                    coalesce(sum(l.unitPriceSnapshot * coalesce(l.receivedQuantity, l.quantity)), 0L))
                from SalesOrder o
                join o.lines l
                where o.status = com.allright.serversales.salesorder.domain.SalesOrderStatus.RECEIVED
                  and o.toWarehouseCode = :toWarehouseCode
                  and o.receivedAt between :from and :to
                  and coalesce(l.receivedQuantity, l.quantity) > 0
            """)
    SalesOrderReceivedSummary sumReceived(@Param("toWarehouseCode") String toWarehouseCode,
                                          @Param("from") LocalDate from,
                                          @Param("to") LocalDate to);

    // 기간 양 끝 날짜를 포함함. 건수가 없는 상태는 행이 나오지 않아 0 채우기는 Service가 함
    @Query("""
                select new com.allright.serversales.salesorder.dto.SalesOrderStatusCount(o.status, count(o))
                from SalesOrder o
                where o.requestedAt between :from and :to
                group by o.status
            """)
    List<SalesOrderStatusCount> countByStatus(@Param("from") LocalDate from, @Param("to") LocalDate to);

    default Page<SalesOrder> search(SalesOrderSearchCriteria criteria, Pageable pageable) {
        return findAll(SalesOrderSpecifications.matching(criteria), pageable);
    }
}
