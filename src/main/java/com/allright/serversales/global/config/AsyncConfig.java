package com.allright.serversales.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

// 발주 출고 알림을 요청 스레드와 분리해서 보냄
@Configuration(proxyBeanMethods = false)
@EnableAsync
public class AsyncConfig {
}
