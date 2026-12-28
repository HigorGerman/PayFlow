package com.payflow.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class HttpClientConfig {

    @Bean
    @Qualifier("authorizerRestClient")
    public RestClient authorizerRestClient(RestClient.Builder builder, PayFlowProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(properties.authorizer().connectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(properties.authorizer().readTimeoutMs()));
        return builder
                .clone()
                .baseUrl(properties.authorizer().url())
                .requestFactory(factory)
                .build();
    }

    @Bean
    @Qualifier("notifierRestClient")
    public RestClient notifierRestClient(RestClient.Builder builder, PayFlowProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(properties.notifier().connectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(properties.notifier().readTimeoutMs()));
        return builder
                .clone()
                .baseUrl(properties.notifier().url())
                .requestFactory(factory)
                .build();
    }
}
