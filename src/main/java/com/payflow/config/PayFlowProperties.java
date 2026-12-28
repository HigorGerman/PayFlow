package com.payflow.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "payflow")
public record PayFlowProperties(
        SecurityProperties security,
        RateLimitProperties ratelimit,
        WalletProperties wallet,
        ExternalEndpointProperties authorizer,
        ExternalEndpointProperties notifier,
        MessagingProperties messaging,
        OutboxProperties outbox
) {
    public record SecurityProperties(JwtProperties jwt) {
    }

    public record JwtProperties(
            String secret,
            long expirationSeconds,
            String issuer
    ) {
    }

    public record RateLimitProperties(
            boolean enabled,
            String provider,
            boolean failOpen,
            int loginMaxRequests,
            int loginWindowSeconds,
            int transferMaxRequests,
            int transferWindowSeconds
    ) {
    }

    public record WalletProperties(boolean allowInitialBalance) {
    }

    public record ExternalEndpointProperties(
            String url,
            int connectTimeoutMs,
            int readTimeoutMs
    ) {
    }

    public record MessagingProperties(
            String exchange,
            String routingKey,
            String queue,
            String dlx,
            String dlqRoutingKey,
            String dlq
    ) {
    }

    public record OutboxProperties(
            boolean pollEnabled,
            long pollIntervalMs,
            int batchSize
    ) {
    }
}
