package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrderActivity;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SalesOrderActivityRepository extends JpaRepository<SalesOrderActivity, Long> {

    Optional<SalesOrderActivity> findFirstByOrderNumberAndActionOrderByOccurredAtDescIdDesc(
            String orderNumber, SalesOrderStatus action);

    List<SalesOrderActivity> findTop5ByEmployeeNumberOrderByOccurredAtDescIdDesc(
            String employeeNumber);
}
