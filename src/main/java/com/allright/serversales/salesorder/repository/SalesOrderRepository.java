package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    @Query(value = "SELECT nextval('sales_order_no_seq')", nativeQuery = true)
    long nextNumberSequence();

    Optional<SalesOrder> findByIdempotencyKey(String idempotencyKey);

    Optional<SalesOrder> findBySoNumber(String soNumber);
}
