package com.allright.serversales.salesorder.service;

import com.allright.serversales.salesorder.domain.SalesOrderActivity;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderActivityResponse;
import com.allright.serversales.salesorder.repository.SalesOrderActivityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SalesOrderActivityService {

    private final SalesOrderActivityRepository salesOrderActivityRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String orderNumber, String employeeNumber, SalesOrderStatus action) {
        salesOrderActivityRepository.save(new SalesOrderActivity(
                orderNumber, employeeNumber, action, OffsetDateTime.now(clock)));
    }

    public List<SalesOrderActivityResponse> getRecentActivities(String employeeNumber) {
        return salesOrderActivityRepository
                .findTop5ByEmployeeNumberOrderByOccurredAtDescIdDesc(employeeNumber)
                .stream()
                .map(activity -> new SalesOrderActivityResponse(
                        "SO",
                        activity.getOrderNumber(),
                        activity.getAction().name(),
                        activity.getOccurredAt()
                ))
                .toList();
    }
}
