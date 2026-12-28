package com.payflow.domain.exception;

import org.springframework.http.HttpStatus;

public class ForbiddenOperationException extends PayFlowException {

    public ForbiddenOperationException(String errorCode, String detail) {
        super(HttpStatus.FORBIDDEN, errorCode, "Acesso negado", detail);
    }
}
