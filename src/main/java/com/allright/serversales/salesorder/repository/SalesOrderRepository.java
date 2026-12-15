package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCriteria;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SalesOrderRepository
        extends JpaRepository<SalesOrder, Long>, JpaSpecificationExecutor<SalesOrder> {

    @Query(value = "SELECT nextval('sales_order_no_seq')", nativeQuery = true)
    long nextNumberSequence();

    Optional<SalesOrder> findByIdempotencyKey(String idempotencyKey);

    Optional<SalesOrder> findBySoNumber(String soNumber);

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
                                and o.desiredDate < :today then 1 end))
                from SalesOrder o
                where :toWarehouseCode is null or o.toWarehouseCode = :toWarehouseCode
            """)
    SalesOrderKpiCount countKpi(@Param("toWarehouseCode") String toWarehouseCode,
                                @Param("today") LocalDate today);

    default Page<SalesOrder> search(SalesOrderSearchCriteria criteria, Pageable pageable) {
        return findAll(SalesOrderSpecifications.matching(criteria), pageable);
    }
}
