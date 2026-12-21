package com.allright.serversales.salesorder.service;

import com.allright.serversales.salesorder.domain.SalesOrderActivity;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.response.SalesOrderActivityResponse;
import com.allright.serversales.salesorder.repository.SalesOrderActivityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class SalesOrderActivityService {

    private final SalesOrderActivityRepository salesOrderActivityRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public SalesOrderActivity record(String orderNumber, String employeeNumber, SalesOrderStatus action) {
        return salesOrderActivityRepository.save(new SalesOrderActivity(
                orderNumber, employeeNumber, action, OffsetDateTime.now(clock)));
    }

    public Optional<SalesOrderActivity> findLatest(String orderNumber, SalesOrderStatus action) {
        return salesOrderActivityRepository
                .findFirstByOrderNumberAndActionOrderByOccurredAtDescIdDesc(orderNumber, action);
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
