package com.allright.serversales.dashboard.service;

import com.allright.serversales.dashboard.client.ProcurementTodoClient;
import com.allright.serversales.dashboard.client.WarehouseNameClient;
import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DashboardTodosTransactionTest {

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private SalesOrderRepository salesOrderRepository;

    @MockitoBean
    private WarehouseNameClient warehouseNameClient;

    @MockitoBean
    private ProcurementTodoClient procurementTodoClient;

    @Test
    @DisplayName("발주 품목을 요약하고 Inventory와 Procurement는 Sales 트랜잭션 밖에서 조회한다")
    void getTodos_fetchesExternalDataOutsideTransaction() {
        String suffix = UUID.randomUUID().toString().substring(0, 12);
        String soNumber = "SO-TEST-" + suffix;
        String branch = "WH-TEST-" + suffix;
        LocalDate newest = LocalDate.of(2099, 1, 1);
        SalesOrder order = SalesOrder.request(soNumber, "WH-HQ-001", branch, newest,
                SalesOrderPriority.NORMAL, newest, "BR001", null, "todo-" + suffix, "hash");
        order.addLine("SKU-1", "오일 필터", 100L, 1);
        order.addLine("SKU-2", "에어 필터", 200L, 1);
        SalesOrder saved = salesOrderRepository.saveAndFlush(order);

        try {
            when(warehouseNameClient.getName(anyString())).thenAnswer(invocation -> {
                assertOutsideSalesTransaction("Inventory");
                return branch.equals(invocation.getArgument(0)) ? "테스트 지점" : null;
            });
            when(procurementTodoClient.findConfirmedOrders(eq("HQ_MANAGER"), any(), any()))
                    .thenAnswer(invocation -> {
                        assertOutsideSalesTransaction("Procurement");
                        return List.of();
                    });

            var result = dashboardService.getTodos(new Tenancy("HQ", "HQ"), "HQ_MANAGER", null);

            assertThat(result.approvalPending()).anySatisfy(todo -> {
                assertThat(todo.soNumber()).isEqualTo(soNumber);
                assertThat(todo.summary()).isEqualTo("오일 필터 외 1건");
                assertThat(todo.branchName()).isEqualTo("테스트 지점");
            });
            verify(procurementTodoClient).findConfirmedOrders(eq("HQ_MANAGER"), any(), any());
        } finally {
            salesOrderRepository.deleteById(saved.getId());
        }
    }

    private void assertOutsideSalesTransaction(String service) {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                .as("%s 호출 시 Sales DB 트랜잭션", service)
                .isFalse();
    }
}
