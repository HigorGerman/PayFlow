package com.payflow.ratelimit;

import com.payflow.config.PayFlowProperties;
import com.payflow.domain.exception.RateLimitExceededException;
import com.payflow.observability.PayFlowMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "payflow.ratelimit.provider", havingValue = "redis", matchIfMissing = true)
public class RedisRateLimiterService implements RateLimiterService {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimiterService.class);
    private static final String KEY_PREFIX = "payflow:ratelimit:";

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> FIXED_WINDOW_LUA = new DefaultRedisScript<>(
            """
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            local ttl = redis.call('PTTL', KEYS[1])
            if ttl < 0 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
                ttl = tonumber(ARGV[1])
            end
            return {current, ttl}
            """,
            List.class
    );

    private final StringRedisTemplate redisTemplate;
    private final PayFlowProperties properties;
    private final PayFlowMetrics metrics;

    public RedisRateLimiterService(StringRedisTemplate redisTemplate,
                                   PayFlowProperties properties,
                                   PayFlowMetrics metrics) {
        this.redisTemplate = redisTemplate;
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
        String key = KEY_PREFIX + "login:" + ip + ":" + normalizedEmail;
        checkBucket(
                key,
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
        String key = KEY_PREFIX + "transfer:" + authenticatedUserId;
        checkBucket(
                key,
                properties.ratelimit().transferMaxRequests(),
                properties.ratelimit().transferWindowSeconds(),
                "transfer",
                "Limite de frequência de transferências atingido. Aguarde alguns instantes."
        );
    }

    @Override
    public void resetAll() {
        try {
            Set<String> keys = redisTemplate.keys(KEY_PREFIX + "*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        } catch (DataAccessException ex) {
            log.debug("Ignorando falha ao limpar chaves de rate limit no Redis: {}", ex.getMessage());
        }
    }

    private void checkBucket(String key, int maxRequests, int windowSeconds, String scope, String errorMessage) {
        long windowMs = windowSeconds * 1000L;
        try {
            List<?> result = redisTemplate.execute(
                    FIXED_WINDOW_LUA,
                    List.of(key),
                    Long.toString(windowMs)
            );
            if (result == null || result.size() < 2) {
                return;
            }
            long currentCount = ((Number) result.get(0)).longValue();
            long ttlMs = ((Number) result.get(1)).longValue();

            if (currentCount > maxRequests) {
                metrics.recordRateLimitBlocked(scope);
                long retryAfterSec = Math.max(1L, (ttlMs + 999L) / 1000L);
                throw new RateLimitExceededException(retryAfterSec, errorMessage);
            }
        } catch (DataAccessException ex) {
            if (properties.ratelimit().failOpen()) {
                log.warn("Redis indisponível para rate-limit (modo fail-open ativo, escopo={}): {}",
                        scope, ex.getMessage());
                return;
            }
            throw ex;
        }
    }
}
