package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCriteria;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface SalesOrderRepository
        extends JpaRepository<SalesOrder, Long>, JpaSpecificationExecutor<SalesOrder> {

    @Query(value = "SELECT nextval('sales_order_no_seq')", nativeQuery = true)
    long nextNumberSequence();

    Optional<SalesOrder> findByIdempotencyKey(String idempotencyKey);

    Optional<SalesOrder> findBySoNumber(String soNumber);

    default Page<SalesOrder> search(SalesOrderSearchCriteria criteria, Pageable pageable) {
        return findAll(SalesOrderSpecifications.matching(criteria), pageable);
    }
}
