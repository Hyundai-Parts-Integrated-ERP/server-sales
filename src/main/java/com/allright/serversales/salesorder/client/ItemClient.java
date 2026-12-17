package com.allright.serversales.salesorder.client;

import java.util.Collection;
import java.util.Map;

public interface ItemClient {

    // SKU별 부품 정보. Item에 없는 SKU는 결과에 포함되지 않음
    Map<String, ItemInfo> lookup(Collection<String> skus);
}
