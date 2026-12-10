package com.allright.serversales.salesorder.repository;

import com.allright.serversales.salesorder.domain.SalesOrder;
import com.allright.serversales.salesorder.domain.SalesOrderLine;
import com.allright.serversales.salesorder.domain.SalesOrderStatus;
import com.allright.serversales.salesorder.dto.SalesOrderSearchCriteria;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class SalesOrderSpecifications {

    public static Specification<SalesOrder> matching(SalesOrderSearchCriteria criteria) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.between(root.<LocalDate>get("requestedAt"), criteria.from(), criteria.to()));
            predicates.add(root.get("status").in(criteria.statuses()));

            if (hasText(criteria.toWarehouseCode())) {
                predicates.add(cb.equal(root.get("toWarehouseCode"), criteria.toWarehouseCode()));
            }
            if (criteria.priority() != null) {
                predicates.add(cb.equal(root.get("priority"), criteria.priority()));
            }
            // SO 번호 또는 지점 코드 부분 일치. %, _는 문자 그대로 검색
            if (hasText(criteria.keyword())) {
                String pattern = "%" + criteria.keyword().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_") + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("soNumber")), pattern, '\\'),
                        cb.like(cb.lower(root.get("toWarehouseCode")), pattern, '\\')));
            }
            // 해당 SKU 라인이 하나라도 있는 발주
            if (hasText(criteria.sku())) {
                Subquery<Long> subquery = query.subquery(Long.class);
                Root<SalesOrderLine> line = subquery.from(SalesOrderLine.class);
                subquery.select(line.get("id")).where(
                        cb.equal(line.get("salesOrder"), root),
                        cb.equal(line.get("sku"), criteria.sku()));
                predicates.add(cb.exists(subquery));
            }
            if (criteria.delayed() != null) {
                Predicate late = cb.and(
                        cb.equal(root.get("status"), SalesOrderStatus.APPROVED),
                        cb.lessThan(root.<LocalDate>get("desiredDate"), criteria.today()));
                predicates.add(criteria.delayed() ? late : cb.not(late));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
