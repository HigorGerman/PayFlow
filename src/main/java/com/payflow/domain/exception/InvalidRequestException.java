package com.payflow.domain.exception;

import org.springframework.http.HttpStatus;

public class InvalidRequestException extends PayFlowException {

    public InvalidRequestException(String errorCode, String detail) {
        super(HttpStatus.BAD_REQUEST, errorCode, "Requisição inválida", detail);
    }
}
