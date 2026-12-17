package com.allright.serversales.notification.client;

import com.allright.serversales.global.auth.AuthHeaders;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class NotificationClientConfig {

    @Bean
    public RestClient notificationRestClient(@Value("${notification.url}") String baseUrl,
                                             @Value("${internal.token}") String internalToken) {
        // 알림 지연이 쌓이지 않도록 다른 연동과 같은 시간으로 제한
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader(AuthHeaders.INTERNAL_TOKEN, internalToken)
                .requestFactory(factory)
                .build();
    }
}
