package com.payflow.domain.exception;

import org.springframework.http.HttpStatus;

public class RateLimitExceededException extends PayFlowException {

    private final long retryAfterSeconds;

    public RateLimitExceededException(long retryAfterSeconds, String detail) {
        super(
                HttpStatus.TOO_MANY_REQUESTS,
                "RATE_LIMIT_EXCEEDED",
                "Limite de requisições excedido",
                detail
        );
        this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
