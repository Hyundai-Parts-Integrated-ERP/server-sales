package com.allright.serversales.dashboard.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class ProcurementClientConfig {

    @Bean
    public RestClient procurementRestClient(@Value("${procurement.url}") String baseUrl) {
        // 대시보드 하나가 Procurement 지연 때문에 오래 멈추지 않도록 Inventory와 같은 제한을 둠
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }
}
