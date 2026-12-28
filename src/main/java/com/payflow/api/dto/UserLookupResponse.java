package com.payflow.api.dto;

import com.payflow.domain.enums.AccountType;

import java.util.UUID;

public record UserLookupResponse(
        UUID id,
        String fullName,
        String maskedDocument,
        AccountType accountType
) {
}
