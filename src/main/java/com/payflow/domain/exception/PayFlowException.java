package com.payflow.domain.exception;

import org.springframework.http.HttpStatus;

public abstract class PayFlowException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final String title;

    protected PayFlowException(HttpStatus status, String errorCode, String title, String detail) {
        super(detail);
        this.status = status;
        this.errorCode = errorCode;
        this.title = title;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getTitle() {
        return title;
    }
}
