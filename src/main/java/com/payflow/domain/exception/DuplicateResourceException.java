package com.payflow.domain.exception;

import org.springframework.http.HttpStatus;

public class DuplicateResourceException extends PayFlowException {

    public DuplicateResourceException(String errorCode, String detail) {
        super(HttpStatus.CONFLICT, errorCode, "Conflito de unicidade", detail);
    }
}
