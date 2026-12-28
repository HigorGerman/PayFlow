package com.payflow.domain.exception;

import org.springframework.http.HttpStatus;

public class IdempotencyConflictException extends PayFlowException {

    public IdempotencyConflictException(String errorCode, String detail) {
        super(HttpStatus.CONFLICT, errorCode, "Conflito de idempotência", detail);
    }
}
