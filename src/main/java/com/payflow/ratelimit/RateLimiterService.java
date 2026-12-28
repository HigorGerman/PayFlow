package com.payflow.ratelimit;

import java.util.UUID;

public interface RateLimiterService {

    void enforceLoginLimit(String clientIp, String email);

    void enforceTransferLimit(UUID authenticatedUserId);

    default void resetAll() {
    }
}
