package com.allright.serversales.global.auth;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;

public record Tenancy(String type, String code) {

    private static final String HQ = "HQ";
    private static final String BRANCH = "BRANCH";

    // 소속 헤더가 없으면 인증되지 않은 요청으로 봄
    public static Tenancy of(String type, String code) {
        if (type == null || type.isBlank() || code == null || code.isBlank()) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED);
        }
        return new Tenancy(type, code);
    }

    public boolean isBranch() {
        return BRANCH.equals(type);
    }

    public boolean isHq() {
        return HQ.equals(type);
    }

    // 본사는 모든 창고, 지점은 자기 지점 창고만 접근할 수 있음
    public boolean canAccess(String warehouseCode) {
        if (HQ.equals(type)) {
            return true;
        }
        return BRANCH.equals(type) && code.equals(warehouseCode);
    }
}
