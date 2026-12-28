package com.payflow.domain.exception;

import org.springframework.http.HttpStatus;

public class UnauthorizedException extends PayFlowException {

    public UnauthorizedException(String errorCode, String detail) {
        super(HttpStatus.UNAUTHORIZED, errorCode, "Falha de autenticação", detail);
    }
}
