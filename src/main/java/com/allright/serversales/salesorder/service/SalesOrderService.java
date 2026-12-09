package com.allright.serversales.salesorder.service;

import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.global.exception.ErrorResponse;
import com.allright.serversales.salesorder.client.ItemClient;
import com.allright.serversales.salesorder.client.ItemInfo;
import com.allright.serversales.salesorder.client.WarehouseClient;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.dto.SalesOrderCreateRequest;
import com.allright.serversales.salesorder.dto.SalesOrderResponse;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class SalesOrderService {

    private final SalesOrderRepository salesOrderRepository;
    private final ItemClient itemClient;
    private final WarehouseClient warehouseClient;
    private final Clock clock;

    @Transactional
    public SalesOrderResponse create(Tenancy tenancy,
                                     String employeeNumber,
                                     String idempotencyKey,
                                     SalesOrderCreateRequest request) {
        // 소속 검사 (Branch만 가능)
        if (!tenancy.isBranch()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }

        // 이미 사용된 IdempotencyKey인지 검사
        Optional<SalesOrder> previous = salesOrderRepository.findByIdempotencyKey(idempotencyKey);
        if (previous.isPresent()) {
            SalesOrder found = previous.get();
            // 다른 지점의 주문이면 이전 결과를 돌려주지 않음
            if (!tenancy.canAccess(found.getToWarehouseCode())
                    || !found.hasSameRequest(request.sha256())) {
                throw new BusinessException(SalesOrderErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            return toResponse(found);
        }

        // 도착 희망일은 오늘부터 60일 후까지만 가능
        LocalDate today = LocalDate.now(clock);
        LocalDate desiredDate = request.desiredDate();
        if (desiredDate.isBefore(today) || desiredDate.isAfter(today.plusDays(60))) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation("desiredDate",
                            "도착 희망일은 오늘부터 60일 후까지 가능합니다.")));
        }

        // 지점의 담당 창고 조회
        String supplyWarehouseCode = warehouseClient.findSupplyWarehouseCode(tenancy.code())
                .orElseThrow(() -> new BusinessException(SalesOrderErrorCode.SUPPLY_WAREHOUSE_NOT_FOUND));

        List<SalesOrderCreateRequest.Line> lines = request.lines();
        List<ItemInfo> items = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            int index = i;
            items.add(itemClient.findBySku(lines.get(i).sku())
                    .orElseThrow(() -> new BusinessException(
                            SalesOrderErrorCode.ITEM_NOT_FOUND,
                            List.of(new ErrorResponse.FieldViolation("lines[" + index + "].sku",
                                    "존재하지 않는 SKU입니다.")))));
        }

        SalesOrderPriority priority = request.priority() == null
                ? SalesOrderPriority.NORMAL
                : request.priority();
        long sequence = salesOrderRepository.nextNumberSequence();
        String soNumber = String.format("SO-%d-%04d", today.getYear(), sequence);

        SalesOrder order = SalesOrder.request(
                soNumber,
                supplyWarehouseCode,
                tenancy.code(),
                today,
                priority,
                request.desiredDate(),
                employeeNumber,
                request.note(),
                idempotencyKey,
                request.sha256()
        );

        for (int i = 0; i < lines.size(); i++) {
            ItemInfo item = items.get(i);
            order.addLine(item.sku(), item.name(), item.unitPrice(), lines.get(i).quantity());
        }

        return toResponse(salesOrderRepository.save(order));
    }

    @Transactional(readOnly = true)
    public SalesOrderResponse getDetail(Tenancy tenancy, String soNumber) {
        SalesOrder order = salesOrderRepository.findBySoNumber(soNumber)
                // 본사는 어느 지점 창고든 조회 가능
                .filter(found -> tenancy.canAccess(found.getToWarehouseCode()))
                // 없거나 범위 밖이면 404 반환
                .orElseThrow(() -> new BusinessException(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));

        return toResponse(order);
    }

    private SalesOrderResponse toResponse(SalesOrder order) {
        return new SalesOrderResponse(
                order.getSoNumber(),
                order.getStatus().name(),
                order.getPriority().name(),
                order.getRequestedBy(),
                order.getDesiredDate(),
                order.getFromWarehouseCode(),
                order.getToWarehouseCode(),
                order.getRequestedAt(),
                order.getTotalAmount(),
                order.getNote(),
                order.getLines().stream()
                        .map(l -> new SalesOrderResponse.Line(
                                l.getLineNo(), l.getSku(), l.getNameSnapshot(),
                                l.getUnitPriceSnapshot(), l.getQuantity()))
                        .toList()
        );
    }
}
