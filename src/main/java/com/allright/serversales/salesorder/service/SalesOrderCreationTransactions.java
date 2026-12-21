package com.allright.serversales.salesorder.service;

import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SalesOrderCreationTransactions {

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderActivityService salesOrderActivityService;

    @Transactional
    public SalesOrder saveRequested(SalesOrder order) {
        SalesOrder saved = salesOrderRepository.saveAndFlush(order);
        salesOrderActivityService.record(
                saved.getSoNumber(), saved.getRequestedBy(), SalesOrderStatus.REQUESTED);
        return saved;
    }
}
