package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrderActivity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SalesOrderActivityRepository extends JpaRepository<SalesOrderActivity, Long> {

    List<SalesOrderActivity> findTop5ByEmployeeNumberOrderByOccurredAtDescIdDesc(
            String employeeNumber);
}
