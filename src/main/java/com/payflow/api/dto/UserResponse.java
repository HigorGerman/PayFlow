package com.payflow.api.dto;

import com.payflow.domain.enums.AccountType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String fullName,
        String document,
        String email,
        AccountType accountType,
        UUID walletId,
        BigDecimal balance,
        Instant createdAt
) {
}
