package com.payflow.api.dto;

import com.payflow.domain.enums.AccountType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record WalletResponse(
        UUID walletId,
        UUID userId,
        String fullName,
        AccountType accountType,
        BigDecimal balance,
        Instant updatedAt
) {
}
