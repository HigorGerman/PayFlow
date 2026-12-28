package com.payflow.domain.exception;

import org.springframework.http.HttpStatus;

public class BusinessRuleException extends PayFlowException {

    public BusinessRuleException(String errorCode, String title, String detail) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, errorCode, title, detail);
    }
}
