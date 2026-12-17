package com.allright.serversales.salesorder.client;

import com.allright.serversales.global.auth.AuthHeaders;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class ItemClientConfig {

    @Bean
    public RestClient itemRestClient(@Value("${item.url}") String baseUrl,
                                     @Value("${internal.token}") String internalToken) {
        // Item이 응답하지 않을 때 발주 작성 요청이 오래 잡히지 않도록 제한
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        // Item internal API는 내부 토큰을 검사함
        return RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader(AuthHeaders.INTERNAL_TOKEN, internalToken)
                .requestFactory(factory)
                .build();
    }
}
