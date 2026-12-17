package com.allright.serversales.salesorder.client;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class HttpItemClient implements ItemClient {

    // Item lookup API가 한 번에 받는 SKU 최대 개수
    static final int MAX_LOOKUP_SIZE = 500;

    private static final ParameterizedTypeReference<List<ItemInfo>> ITEM_LIST = new ParameterizedTypeReference<>() {};

    private final RestClient itemRestClient;

    @Override
    public Map<String, ItemInfo> lookup(Collection<String> skus) {
        List<String> distinctSkus = skus.stream().distinct().toList();
        if (distinctSkus.isEmpty()) {
            return Map.of();
        }

        // 발주 라인 수 제한이 없어 500개를 넘을 수 있으므로 나눠서 호출함
        Map<String, ItemInfo> result = new HashMap<>();
        for (int from = 0; from < distinctSkus.size(); from += MAX_LOOKUP_SIZE) {
            List<String> chunk = distinctSkus.subList(from, Math.min(from + MAX_LOOKUP_SIZE, distinctSkus.size()));
            for (ItemInfo item : call(chunk)) {
                result.putIfAbsent(item.sku(), item);
            }
        }
        return result;
    }

    // 품목명과 단가 없이는 발주를 만들 수 없으므로 실패는 503으로 끝냄
    private List<ItemInfo> call(List<String> skus) {
        try {
            List<ItemInfo> items = itemRestClient.post()
                    .uri("/internal/items/lookup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new LookupRequest(skus))
                    .retrieve()
                    .body(ITEM_LIST);
            if (items == null) {
                throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE);
            }
            return items;
        } catch (RestClientException e) {
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        }
    }

    private record LookupRequest(List<String> skus) {
    }
}
