package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.dto.SalesOrderKpiCount;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCriteria;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface SalesOrderRepository
        extends JpaRepository<SalesOrder, Long>, JpaSpecificationExecutor<SalesOrder> {

    @Query(value = "SELECT nextval('sales_order_no_seq')", nativeQuery = true)
    long nextNumberSequence();

    Optional<SalesOrder> findByIdempotencyKey(String idempotencyKey);

    Optional<SalesOrder> findBySoNumber(String soNumber);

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
