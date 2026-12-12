package com.allright.serversales.salesorder.client;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class HttpWarehouseClient implements WarehouseClient {

    private final RestClient inventoryRestClient;

    @Override
    public Optional<String> findSupplyWarehouseCode(String branchCode) {
        try {
            WarehouseResponse response = inventoryRestClient.get()
                    .uri("/internal/warehouses/{code}", branchCode)
                    .retrieve()
                    .body(WarehouseResponse.class);

            // 2xx인데 본문이 없으면 담당 창고를 알 수 없음. 없는 지점(404)과 구분하려고 장애로 처리함
            if (response == null) {
                throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE);
            }
            return Optional.ofNullable(response.supplyWarehouseCode());
        } catch (HttpClientErrorException.NotFound e) {
            // 없는 지점은 호출 측에서 SUPPLY_WAREHOUSE_NOT_FOUND로 처리
            return Optional.empty();
        } catch (RestClientException e) {
            throw new BusinessException(CommonErrorCode.UPSTREAM_UNAVAILABLE, e);
        }
    }

    private record WarehouseResponse(String supplyWarehouseCode) {}
}
