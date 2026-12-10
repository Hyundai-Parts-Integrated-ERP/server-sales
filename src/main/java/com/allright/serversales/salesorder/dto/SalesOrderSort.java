package com.allright.serversales.salesorder.dto;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import com.allright.serversales.global.exception.ErrorResponse;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Set;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class SalesOrderSort {

    private static final Set<String> FIELDS =
            Set.of("requestedAt", "desiredDate", "totalQuantity", "priority");

    // "필드 , asc|desc" 형식. 값이 없으면 최신순, 방향을 생략하면 오름차순
    public static Sort parse(String value) {
        if (value == null || value.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "requestedAt", "id");
        }
        String[] parts = value.split(",", -1);
        String direction = parts.length == 2 ? parts[1] : "asc";
        if (parts.length > 2 || !FIELDS.contains(parts[0])
        || !(direction.equals("asc") || direction.equals("desc"))) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    List.of(new ErrorResponse.FieldViolation("sort", "정렬 조건이 올바르지 않습니다.")));
        }
        // 값이 같으면 id로 순서를 고정 (페이지 사이 중복, 누락 방지)
        return Sort.by(Sort.Direction.fromString(direction), parts[0], "id");
    }
}
