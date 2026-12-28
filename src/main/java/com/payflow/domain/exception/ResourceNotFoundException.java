package com.payflow.domain.exception;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends PayFlowException {

    public ResourceNotFoundException(String errorCode, String detail) {
        super(HttpStatus.NOT_FOUND, errorCode, "Recurso não encontrado", detail);
    }
}
