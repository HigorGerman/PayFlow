package com.payflow.ratelimit;

import com.payflow.config.PayFlowProperties;
import com.payflow.domain.exception.RateLimitExceededException;
import com.payflow.observability.PayFlowMetrics;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@ConditionalOnProperty(name = "payflow.ratelimit.provider", havingValue = "memory")
public class InMemoryRateLimiterService implements RateLimiterService {

    private record WindowBucket(long count, long expiresAtEpochMs) {
    }

    private final ConcurrentHashMap<String, WindowBucket> buckets = new ConcurrentHashMap<>();
    private final PayFlowProperties properties;
    private final PayFlowMetrics metrics;

    public InMemoryRateLimiterService(PayFlowProperties properties, PayFlowMetrics metrics) {
        this.properties = properties;
        this.metrics = metrics;
    }

    @Override
    public void enforceLoginLimit(String clientIp, String email) {
        if (!properties.ratelimit().enabled()) {
            return;
        }
        String normalizedEmail = email != null ? email.trim().toLowerCase(Locale.ROOT) : "unknown";
        String ip = (clientIp != null && !clientIp.isBlank()) ? clientIp.trim() : "unknown";
        checkBucket(
                "login:" + ip + ":" + normalizedEmail,
                properties.ratelimit().loginMaxRequests(),
                properties.ratelimit().loginWindowSeconds(),
                "login",
                "Muitas tentativas seguidas de autenticação. Aguarde antes de tentar novamente."
        );
    }

    @Override
    public void enforceTransferLimit(UUID authenticatedUserId) {
        if (!properties.ratelimit().enabled()) {
            return;
        }
        checkBucket(
                "transfer:" + authenticatedUserId,
                properties.ratelimit().transferMaxRequests(),
                properties.ratelimit().transferWindowSeconds(),
                "transfer",
                "Limite de frequência de transferências atingido. Aguarde alguns instantes."
        );
    }

    @Override
    public void resetAll() {
        buckets.clear();
    }

    private void checkBucket(String key, int maxRequests, int windowSeconds, String scope, String errorMessage) {
        long now = System.currentTimeMillis();
        long windowMs = windowSeconds * 1000L;

        WindowBucket updated = buckets.compute(key, (k, existing) -> {
            if (existing == null || now >= existing.expiresAtEpochMs()) {
                return new WindowBucket(1L, now + windowMs);
            }
            return new WindowBucket(existing.count() + 1L, existing.expiresAtEpochMs());
        });

        if (updated.count() > maxRequests) {
            metrics.recordRateLimitBlocked(scope);
            long retryAfterSec = Math.max(1L, (updated.expiresAtEpochMs() - now + 999L) / 1000L);
            throw new RateLimitExceededException(retryAfterSec, errorMessage);
        }
    }
}
