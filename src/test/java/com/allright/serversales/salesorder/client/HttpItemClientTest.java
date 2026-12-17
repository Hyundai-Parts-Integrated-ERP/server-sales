package com.allright.serversales.salesorder.client;

import com.allright.serversales.global.exception.BusinessException;
import com.allright.serversales.global.exception.CommonErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HttpItemClientTest {

    static final String LOOKUP_URL = "http://item/internal/items/lookup";

    MockRestServiceServer server;
    HttpItemClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://item");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HttpItemClient(builder.build());
    }

    @Test
    @DisplayName("중복 없이 SKU 목록을 보내고, 응답을 SKU별 품목명, 단가, 활성 여부로 바꾼다")
    void lookup_mapsResponseBySku() {
        server.expect(requestTo(LOOKUP_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.skus.length()").value(2))
                .andRespond(withSuccess("""
                        [{"sku": "OIL-FLT-001", "name": "오일필터", "unit": "EA", "category": "엔진/필터",
                          "unitPrice": 3200, "safetyStock": 10, "active": true}]
                        """, MediaType.APPLICATION_JSON));

        // Item에 없는 SKU는 결과에서 빠짐
        Map<String, ItemInfo> result = client.lookup(List.of("OIL-FLT-001", "OIL-FLT-001", "NO-SUCH"));

        assertThat(result).containsExactly(
                Map.entry("OIL-FLT-001", new ItemInfo("OIL-FLT-001", "오일필터", "EA", 3200L, true)));
        server.verify();
    }

    @Test
    @DisplayName("SKU가 500개를 넘으면 나눠서 호출한다")
    void lookup_splitsOverMaxSize() {
        server.expect(times(2), requestTo(LOOKUP_URL))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        client.lookup(IntStream.rangeClosed(1, HttpItemClient.MAX_LOOKUP_SIZE + 1)
                .mapToObj(i -> "SKU-" + i)
                .toList());

        server.verify();
    }

    @Test
    @DisplayName("Item 호출이 실패하면 UPSTREAM_UNAVAILABLE을 던진다")
    void lookup_upstreamError() {
        server.expect(requestTo(LOOKUP_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.lookup(List.of("OIL-FLT-001")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.UPSTREAM_UNAVAILABLE));
    }
}
