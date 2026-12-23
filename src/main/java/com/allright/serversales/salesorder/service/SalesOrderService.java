package com.allright.serversales.salesorder.service;

import com.allright.serversales.global.auth.Tenancy;
import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.global.exception.ErrorResponse;
import com.allright.serversales.global.response.PageQuery;
import com.allright.serversales.global.response.PageResponse;
import com.allright.serversales.salesorder.client.ItemClient;
import com.allright.serversales.salesorder.client.ItemInfo;
import com.allright.serversales.salesorder.client.StockAvailability;
import com.allright.serversales.salesorder.client.StockClient;
import com.allright.serversales.salesorder.client.WarehouseClient;
import com.allright.serversales.salesorder.domain.DiscrepancyReason;
import com.allright.serversales.salesorder.domain.RejectReason;
import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderActivity;
import com.allright.serversales.salesorder.domain.SalesOrderLine;
import com.allright.serversales.salesorder.domain.SalesOrderPriority;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCondition;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCriteria;
import com.allright.serversales.salesorder.dto.request.SalesOrderCancelRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderCreateRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderReceiveRequest;
import com.allright.serversales.salesorder.dto.request.SalesOrderRejectRequest;
import com.allright.serversales.salesorder.dto.response.SalesOrderAvailabilityResponse;
import com.allright.serversales.salesorder.dto.response.SalesOrderKpiResponse;
import com.allright.serversales.salesorder.dto.response.SalesOrderResponse;
import com.allright.serversales.salesorder.dto.response.SalesOrderSummaryResponse;
import com.allright.serversales.salesorder.event.SalesOrderReceivedWithDiscrepancyEvent;
import com.allright.serversales.salesorder.exception.SalesOrderErrorCode;
import com.allright.serversales.salesorder.repository.SalesOrderRepository;
import com.allright.serversales.salesorder.repository.SalesOrderSpecifications;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SalesOrderService {

    private static final int MAX_AVAILABILITY_SKUS = 50;
    private static final String BRANCH_IDEMPOTENCY_CONSTRAINT = "uk_sales_orders_branch_idempotency";

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderCreationTransactions creationTransactions;
    private final SalesOrderActivityService salesOrderActivityService;
    private final ItemClient itemClient;
    private final WarehouseClient warehouseClient;
    private final StockClient stockClient;
    private final SalesOrderApprovalTransactions approvalTransactions;
    private final SalesOrderReceiptAttemptService receiptAttemptService;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public SalesOrderResponse create(Tenancy tenancy,
                                     String employeeNumber,
                                     String idempotencyKey,
                                     SalesOrderCreateRequest request) {
        // 소속 검사 (Branch만 가능)
        if (!tenancy.isBranch()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }

        String branchCode = tenancy.code();
        String fingerprint = request.fingerprint();
        Optional<SalesOrder> previous =
                salesOrderRepository.findByToWarehouseCodeAndIdempotencyKey(branchCode, idempotencyKey);
        if (previous.isPresent()) {
            return replayCreation(previous.get(), request, fingerprint);
        }

        // 도착 희망일은 오늘부터 60일 후까지만 가능
        LocalDate today = LocalDate.now(clock);
        LocalDate desiredDate = request.desiredDate();
        if (desiredDate.isBefore(today) || desiredDate.isAfter(today.plusDays(60))) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation("desiredDate",
                            "도착 희망일은 오늘부터 60일 후까지 가능합니다.")));
        }

        List<SalesOrderCreateRequest.Line> lines = request.lines();
        List<String> skus = lines.stream().map(SalesOrderCreateRequest.Line::sku).distinct().toList();
        if (skus.size() > MAX_AVAILABILITY_SKUS) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation("lines",
                            "서로 다른 SKU는 최대 50개까지 발주할 수 있습니다.")));
        }

        // 지점의 담당 창고 조회
        String supplyWarehouseCode = warehouseClient.findSupplyWarehouseCode(tenancy.code())
                .orElseThrow(() -> new BusinessException(SalesOrderErrorCode.SUPPLY_WAREHOUSE_NOT_FOUND));

        // 라인마다 호출하지 않고 한 번에 조회함
        Map<String, ItemInfo> found = itemClient.lookup(skus);
        List<ItemInfo> items = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            ItemInfo item = found.get(lines.get(i).sku());
            // 단종 등으로 비활성인 부품은 새로 발주할 수 없어 없는 부품과 같게 막음
            if (item == null || !item.active()) {
                throw new BusinessException(SalesOrderErrorCode.ITEM_NOT_FOUND,
                        List.of(new ErrorResponse.FieldViolation("lines[" + i + "].sku",
                                item == null ? "존재하지 않는 SKU입니다." : "비활성 부품입니다.")));
            }
            items.add(item);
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
                fingerprint
        );

        for (int i = 0; i < lines.size(); i++) {
            ItemInfo item = items.get(i);
            order.addLine(item.sku(), item.name(), item.unit(), item.unitPrice(), lines.get(i).quantity());
        }

        try {
            return toResponse(creationTransactions.saveRequested(order));
        } catch (DataIntegrityViolationException e) {
            if (!isBranchIdempotencyConflict(e)) {
                throw e;
            }
            // 저장 트랜잭션이 롤백된 뒤 먼저 커밋된 발주를 다시 조회함
            SalesOrder existing = salesOrderRepository.findByToWarehouseCodeAndIdempotencyKey(branchCode, idempotencyKey)
                    .orElseThrow(() -> e);
            return replayCreation(existing, request, fingerprint);
        }
    }

    private SalesOrderResponse replayCreation(SalesOrder existing, SalesOrderCreateRequest request, String fingerprint) {
        // 이전 문자열 형식은 메모 미입력과 문자열 "null"을 같은 값으로 표현함
        if (existing.hasSameRequest(fingerprint)
                || (Objects.equals(existing.getNote(), request.note())
                && existing.hasSameRequest(request.legacyFingerprint()))) {
            return toResponse(existing);
        }
        throw new BusinessException(SalesOrderErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    private boolean isBranchIdempotencyConflict(DataIntegrityViolationException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return BRANCH_IDEMPOTENCY_CONSTRAINT.equals(violation.getConstraintName());
            }
        }
        return false;
    }

    private static void requireHqManagerOrAdmin(Tenancy tenancy, String role) {
        boolean allowedRole = "ADMIN".equals(role) || "HQ_MANAGER".equals(role);
        if (!tenancy.isHq() || !allowedRole) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public SalesOrderResponse approve(Tenancy tenancy, String employeeNumber, String role, String soNumber) {
        requireHqManagerOrAdmin(tenancy, role);

        var attempt = approvalTransactions.begin(soNumber, employeeNumber);
        if (!stockClient.isReservationCommitted(soNumber)) {
            try {
                stockClient.reserve(attempt.order(), attempt.performedBy());
            } catch (BusinessException e) {
                if (attempt.first() && e.getErrorCode() == SalesOrderErrorCode.INSUFFICIENT_STOCK) {
                    approvalTransactions.discardFirstAttempt(soNumber);
                }
                throw e;
            }
        }

        return toResponse(approvalTransactions.complete(
                soNumber, employeeNumber, LocalDate.now(clock), currentTraceId()));
    }

    @Transactional
    public SalesOrderResponse reject(Tenancy tenancy, String employeeNumber, String role,
                                     String soNumber, SalesOrderRejectRequest request) {
        requireHqManagerOrAdmin(tenancy, role);

        SalesOrder order = salesOrderRepository.findBySoNumberForUpdate(soNumber)
                .orElseThrow(() -> new BusinessException(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));

        // 이미 처리된 발주를 덮어쓰면 승인으로 예약된 재고가 풀리지 않은 채 REJECTED가 되므로 먼저 막음
        if (!order.isRequested()) {
            throw new BusinessException(SalesOrderErrorCode.INVALID_STATUS_TRANSITION);
        }

        // OTHER 사유는 코드만으로 이유를 알 수 없어 지점이 확인할 메모가 있어야 함
        if (request.reasonCode() == RejectReason.OTHER && (request.memo() == null || request.memo().isBlank())) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation("memo",
                            "사유가 OTHER이면 메모가 필요합니다.")));
        }

        if (approvalTransactions.isPending(soNumber)) {
            throw new BusinessException(SalesOrderErrorCode.STOCK_COMMAND_BUSY);
        }

        // 승인과 달리 예약한 재고가 없어서 Inventory를 호출하지 않음
        order.reject(request.reasonCode(), request.memo());
        var activity = salesOrderActivityService.record(order.getSoNumber(), employeeNumber, SalesOrderStatus.REJECTED);

        return toResponse(order, activity);
    }

    @Transactional
    public SalesOrderResponse cancel(Tenancy tenancy, String employeeNumber, String role, String soNumber,
                                     SalesOrderCancelRequest request) {
        if (tenancy.isHq()) {
            requireHqManagerOrAdmin(tenancy, role);
        }

        SalesOrder order = salesOrderRepository.findBySoNumberForUpdate(soNumber)
                // 지점은 자기 지점 발주만 볼 수 있으므로 범위 밖은 404 반환
                .filter(found -> tenancy.canAccess(found.getToWarehouseCode()))
                .orElseThrow(() -> new BusinessException(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));

        if (tenancy.isBranch()) {
            if (!"BRANCH_MANAGER".equals(role) && !order.getRequestedBy().equals(employeeNumber)) {
                throw new BusinessException(CommonErrorCode.FORBIDDEN);
            }
            // 승인된 발주는 예약된 재고를 풀어야 해서 본사만 취소 가능
            if (order.getStatus() == SalesOrderStatus.APPROVED) {
                throw new BusinessException(CommonErrorCode.FORBIDDEN);
            }
        }

        // 이미 처리가 끝난 발주를 되돌리면 안 되므로 취소 가능한 상태만 통과시킴
        if (order.getStatus() != SalesOrderStatus.REQUESTED && order.getStatus() != SalesOrderStatus.APPROVED) {
            throw new BusinessException(SalesOrderErrorCode.INVALID_STATUS_TRANSITION);
        }

        // 본사 취소는 지점이 이유를 알 수 있어야 해서 사유가 있어야 함
        if (tenancy.isHq() && (request.reason() == null || request.reason().isBlank())) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation("reason",
                            "본사가 취소할 때는 사유가 필요합니다.")));
        }

        if (order.isRequested() && approvalTransactions.isPending(soNumber)) {
            throw new BusinessException(SalesOrderErrorCode.STOCK_COMMAND_BUSY);
        }

        // APPROVED만 예약한 재고가 있어 해제함. 해제가 실패하면 예외가 나가므로 상태는 APPROVED로 남음
        if (order.getStatus() == SalesOrderStatus.APPROVED) {
            if (receiptAttemptService.exists(soNumber)) {
                throw new BusinessException(SalesOrderErrorCode.STOCK_COMMAND_BUSY);
            }
            stockClient.release(order, employeeNumber);
        }
        order.cancel(request.reason());
        var activity = salesOrderActivityService.record(order.getSoNumber(), employeeNumber, SalesOrderStatus.CANCELED);

        return toResponse(order, activity);
    }

    @Transactional
    public SalesOrderResponse receive(Tenancy tenancy, String employeeNumber, String soNumber,
                                      SalesOrderReceiveRequest request) {
        SalesOrder order = salesOrderRepository.findBySoNumber(soNumber)
                // 다른 지점 발주는 존재 여부도 알 수 없게 404 반환
                .filter(found -> tenancy.canAccess(found.getToWarehouseCode()))
                .orElseThrow(() -> new BusinessException(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));

        // 도착 확인은 물건을 받은 지점의 일이라 본사는 할 수 없음
        if (!tenancy.isBranch()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }

        // 같은 지점의 다른 사람이 먼저 확인한 경우를 다른 상태 오류와 구분해서 알림
        if (order.getStatus() == SalesOrderStatus.RECEIVED) {
            throw new BusinessException(SalesOrderErrorCode.ALREADY_RECEIVED);
        }
        // 승인되어 예약된 발주만 도착할 수 있음
        if (order.getStatus() != SalesOrderStatus.APPROVED) {
            throw new BusinessException(SalesOrderErrorCode.INVALID_STATUS_TRANSITION);
        }

        LocalDate today = LocalDate.now(clock);
        // 본문이 없으면 기존 화면처럼 승인 수량 전량을 오늘 도착 창고로 받은 것으로 봄
        Map<Integer, Integer> received = request == null
                ? order.getLines().stream().collect(Collectors.toMap(SalesOrderLine::getLineNo, SalesOrderLine::getQuantity))
                : receivedQuantities(order, request.lines());

        boolean discrepancy = order.getLines().stream()
                .anyMatch(line -> received.get(line.getLineNo()) != line.getQuantity());
        DiscrepancyReason reason = request == null ? null : request.discrepancyReasonCode();
        String memo = request == null || request.memo() == null || request.memo().isBlank() ? null : request.memo();
        if (discrepancy && reason == null) {
            throw new BusinessException(SalesOrderErrorCode.DISCREPANCY_REASON_REQUIRED);
        }
        // OTHER는 코드만으로 이유를 알 수 없어 본사가 확인할 메모가 있어야 함
        if (discrepancy && reason == DiscrepancyReason.OTHER && memo == null) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR, List.of(
                    new ErrorResponse.FieldViolation("memo", "차이 사유가 기타이면 메모가 필요합니다.")));
        }

        String receivingWarehouse = request == null || request.receivingWarehouseCode() == null
                || request.receivingWarehouseCode().isBlank()
                ? order.getToWarehouseCode()
                : request.receivingWarehouseCode();
        // 다른 지점 창고로 재고를 넣으면 지점 재고가 맞지 않으므로 자기 지점 창고만 허용
        if (!tenancy.canAccess(receivingWarehouse)) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR, List.of(
                    new ErrorResponse.FieldViolation("receivingWarehouseCode", "자기 지점 창고만 지정할 수 있습니다.")));
        }

        LocalDate requestedDate = request == null ? null : request.receivedDate();
        LocalDate receivedDate = requestedDate == null ? today : requestedDate;
        // 승인 전에 도착할 수 없고 미래 날짜는 기간 집계를 어긋나게 함. 승인일이 없는 예전 발주는 상한만 검사
        if (receivedDate.isAfter(today)
                || (order.getApprovedAt() != null && receivedDate.isBefore(order.getApprovedAt()))) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR, List.of(
                    new ErrorResponse.FieldViolation("receivedDate", "도착일은 승인일부터 오늘까지 가능합니다.")));
        }

        // 받은 수량만 출고 창고에서 빼고 지점에 더함. 받지 못한 수량의 예약은 풀어서 다른 발주가 쓸 수 있게 함
        List<StockClient.StockLine> shipped = new ArrayList<>();
        List<StockClient.StockLine> remaining = new ArrayList<>();
        for (SalesOrderLine line : order.getLines()) {
            int quantity = received.get(line.getLineNo());
            if (quantity > 0) {
                shipped.add(new StockClient.StockLine(line.getSku(), quantity));
            }
            if (line.getQuantity() - quantity > 0) {
                remaining.add(new StockClient.StockLine(line.getSku(), line.getQuantity() - quantity));
            }
        }

        String requestHash = receiptRequestHash(received, receivingWarehouse, requestedDate,
                discrepancy ? reason : null, discrepancy ? memo : null);
        var attempt = receiptAttemptService.begin(soNumber, requestHash, employeeNumber, receivedDate);

        // 이미 반영한 Inventory 명령과 일치하도록 최초 담당자의 사번을 사용함
        if (!shipped.isEmpty()) {
            stockClient.shipReserved(order, shipped, attempt.performedBy());
        }
        if (!remaining.isEmpty()) {
            stockClient.releaseRemaining(order, remaining, attempt.performedBy());
        }
        if (!shipped.isEmpty()) {
            stockClient.increase(order, receivingWarehouse, shipped, attempt.performedBy());
        }

        order.receive(employeeNumber, receivingWarehouse, attempt.receivedDate(), received,
                discrepancy ? reason : null, discrepancy ? memo : null);
        salesOrderActivityService.record(order.getSoNumber(), employeeNumber, SalesOrderStatus.RECEIVED);

        if (discrepancy) {
            eventPublisher.publishEvent(new SalesOrderReceivedWithDiscrepancyEvent(
                    order.getSoNumber(), employeeNumber, reason, currentTraceId()));
        }

        return toResponse(order);
    }

    private String receiptRequestHash(Map<Integer, Integer> quantities, String warehouse,
                                      LocalDate requestedDate, DiscrepancyReason reason, String memo) {
        // 라인 순서와 무관하게 비교하고, 메모가 없는 경우와 문자열 "null"을 구별함
        String payload = new TreeMap<>(quantities) + "|" + requestedDate + "|" + reason
                + "|" + warehouse.length() + ":" + warehouse + "|" + (memo == null ? "" : memo);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // 승인된 모든 라인을 한 번씩 받아야 함. 일부만 보내면 받지 않은 라인의 예약이 처리되지 않음
    private Map<Integer, Integer> receivedQuantities(SalesOrder order, List<SalesOrderReceiveRequest.Line> lines) {
        Map<Integer, SalesOrderLine> approved = order.getLines().stream()
                .collect(Collectors.toMap(SalesOrderLine::getLineNo, Function.identity()));
        Map<Integer, Integer> received = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            SalesOrderReceiveRequest.Line line = lines.get(i);
            SalesOrderLine target = approved.get(line.lineNo());
            if (target == null || received.containsKey(line.lineNo())) {
                throw new BusinessException(CommonErrorCode.VALIDATION_ERROR, List.of(
                        new ErrorResponse.FieldViolation("lines[" + i + "].lineNo", "없거나 중복된 라인 번호입니다.")));
            }
            if (line.receivedQuantity() > target.getQuantity()) {
                throw new BusinessException(SalesOrderErrorCode.QUANTITY_EXCEEDS_APPROVED, List.of(
                        new ErrorResponse.FieldViolation("lines[" + i + "].receivedQuantity",
                                "승인 수량 " + target.getQuantity() + "보다 많습니다.")));
            }
            received.put(line.lineNo(), line.receivedQuantity());
        }
        if (received.size() != approved.size()) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR, List.of(
                    new ErrorResponse.FieldViolation("lines", "승인된 모든 라인을 보내야 합니다.")));
        }
        return received;
    }

    // 알림은 커밋 뒤 다른 스레드에서 보내므로 지금 요청의 추적 ID를 담아 둠
    private String currentTraceId() {
        String traceId = MDC.get("traceId");
        return traceId == null || traceId.isBlank() ? UUID.randomUUID().toString() : traceId;
    }

    @Transactional(readOnly = true)
    public SalesOrderAvailabilityResponse getAvailability(Tenancy tenancy, String soNumber,
                                                          String warehouseCode) {
        // 가용 재고는 승인 판단용이므로 본사만 봄. 지점은 발주 존재 여부도 알 수 없게 먼저 막음
        if (!tenancy.isHq()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }

        SalesOrder order = salesOrderRepository.findBySoNumber(soNumber)
                .orElseThrow(() -> new BusinessException(SalesOrderErrorCode.SALES_ORDER_NOT_FOUND));

        // 창고 지정이 없으면 승인 때 예약하는 창고와 같은 창고를 봐야 하므로 발주에 저장된 출고 창고를 씀
        String targetWarehouse = (warehouseCode == null || warehouseCode.isBlank())
                ? order.getFromWarehouseCode()
                : warehouseCode;

        List<String> skus = order.getLines().stream()
                .map(SalesOrderLine::getSku)
                .distinct()
                .toList();

        // 제한 도입 전에 저장한 발주도 조회할 수 있도록 Inventory 요청을 나눔
        Map<String, StockAvailability> stockBySku = new HashMap<>();
        for (int start = 0; start < skus.size(); start += MAX_AVAILABILITY_SKUS) {
            int end = Math.min(start + MAX_AVAILABILITY_SKUS, skus.size());
            for (StockAvailability stock : stockClient.findAvailability(targetWarehouse, skus.subList(start, end))) {
                stockBySku.put(stock.sku(), stock);
            }
        }

        Map<String, Integer> remainingBySku = new HashMap<>();
        List<SalesOrderAvailabilityResponse.Line> lines = new ArrayList<>();
        for (SalesOrderLine line : order.getLines()) {
            String sku = line.getSku();
            StockAvailability stock = stockBySku.get(sku);
            // 재고를 모르는 라인을 0으로 보여주면 본사가 재고 없음으로 오해함
            if (stock == null) {
                throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE);
            }

            int remaining = remainingBySku.getOrDefault(sku, Math.max(stock.availableQuantity(), 0));
            int covered = Math.min(line.getQuantity(), remaining);
            int shortage = line.getQuantity() - covered;
            remainingBySku.put(sku, remaining - covered);

            lines.add(new SalesOrderAvailabilityResponse.Line(
                    line.getLineNo(), sku, line.getQuantity(), stock.currentQuantity(),
                    stock.reservedQuantity(), stock.availableQuantity(), shortage));
        }

        // 조회 시점 값임을 화면에 알리려고 서버 시계로 조회 시각을 남김
        return new SalesOrderAvailabilityResponse(targetWarehouse, OffsetDateTime.now(clock), lines);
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

    @Transactional(readOnly = true)
    public PageResponse<SalesOrderSummaryResponse> search(Tenancy tenancy,
                                                          SalesOrderSearchCondition condition,
                                                          Sort sort,
                                                          PageQuery pageQuery) {
        if (!tenancy.isHq() && !tenancy.isBranch()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }

        // 조회 기간 (양 끝 날짜 포함 최대 365일)
        LocalDate today = LocalDate.now(clock);
        LocalDate to = condition.to() != null ? condition.to() : today;
        LocalDate from = condition.from() != null ? condition.from() : to.minusDays(90);
        if (from.isAfter(to)) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation("from", "to보다 늦을 수 없습니다.")));
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > 365) {
            throw new BusinessException(CommonErrorCode.PERIOD_TOO_LONG);
        }

        // 상태를 지정하지 않으면 취소, 거절 제외
        List<SalesOrderStatus> statuses = condition.statuses() == null || condition.statuses().isEmpty()
                ? List.of(SalesOrderStatus.REQUESTED, SalesOrderStatus.APPROVED, SalesOrderStatus.RECEIVED)
                : condition.statuses();

        // 지점은 자기 지점으로 고정, 본사는 branchCode로 선택
        String toWarehouseCode = tenancy.isBranch() ? tenancy.code() : condition.branchCode();

        SalesOrderSearchCriteria criteria = new SalesOrderSearchCriteria(
                condition.keyword(), statuses, toWarehouseCode, condition.sku(),
                condition.priority(), condition.delayed(), from, to, today);

        // 너무 큰 page는 조회 위치가 int를 넘으므로 빈 목록으로 응답
        if (pageQuery.isOffsetOverflow()) {
            long total = salesOrderRepository.count(SalesOrderSpecifications.matching(criteria));
            int totalPages = (int) Math.ceil((double) total / pageQuery.size());
            return new PageResponse<>(List.of(), pageQuery.page(), pageQuery.size(), total, totalPages);
        }

        Page<SalesOrderSummaryResponse> result = salesOrderRepository
                .search(criteria, PageRequest.of(pageQuery.page(), pageQuery.size(), sort))
                .map(order -> SalesOrderSummaryResponse.from(order, today));
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public SalesOrderKpiResponse getKpi(Tenancy tenancy) {
        if (!tenancy.isHq() && !tenancy.isBranch()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN);
        }

        // 지점은 자기 지점만, 본사는 전체(null) 조회 가능
        String toWarehouseCode = tenancy.isBranch() ? tenancy.code() : null;

        return SalesOrderKpiResponse.from(
                salesOrderRepository.countKpi(toWarehouseCode, LocalDate.now(clock)));
    }

    public SalesOrderKpiResponse getBranchKpi(String branchCode) {
        // 내부 호출에는 소속 헤더가 없어 요청한 지점 창고가 곧 집계 범위임
        return SalesOrderKpiResponse.from(
                salesOrderRepository.countKpi(branchCode, LocalDate.now(clock)));
    }

    private SalesOrderResponse toResponse(SalesOrder order) {
        SalesOrderActivity activity = switch (order.getStatus()) {
            case REJECTED, CANCELED -> salesOrderActivityService
                    .findLatest(order.getSoNumber(), order.getStatus()).orElse(null);
            default -> null;
        };
        return toResponse(order, activity);
    }

    private SalesOrderResponse toResponse(SalesOrder order, SalesOrderActivity activity) {
        String employee = activity == null ? null : activity.getEmployeeNumber();
        LocalDate date = activity == null ? null : LocalDate.ofInstant(activity.getOccurredAt().toInstant(), clock.getZone());
        boolean rejected = order.getStatus() == SalesOrderStatus.REJECTED;
        boolean canceled = order.getStatus() == SalesOrderStatus.CANCELED;

        return new SalesOrderResponse(
                order.getSoNumber(),
                order.getStatus().name(),
                order.getPriority().name(),
                order.getRequestedBy(),
                order.getDesiredDate(),
                order.getFromWarehouseCode(),
                order.getToWarehouseCode(),
                order.getRequestedAt(),
                order.getApprovedBy(),
                order.getApprovedAt(),
                order.getTotalAmount(),
                order.getNote(),
                order.getRejectReasonCode() == null ? null : order.getRejectReasonCode().name(),
                order.getRejectMemo(),
                rejected ? employee : null,
                rejected ? date : null,
                order.getCancelReason(),
                canceled ? employee : null,
                canceled ? date : null,
                order.getReceivedBy(),
                order.getReceivedAt(),
                order.getReceivingWarehouseCode(),
                order.getDiscrepancyReasonCode() == null ? null : order.getDiscrepancyReasonCode().name(),
                order.getReceiveMemo(),
                order.getLines().stream()
                        .map(l -> new SalesOrderResponse.Line(
                                l.getLineNo(), l.getSku(), l.getNameSnapshot(), l.getUnitSnapshot(),
                                l.getUnitPriceSnapshot(), l.getQuantity(), l.getReceivedQuantity()))
                        .toList()
        );
    }
}
