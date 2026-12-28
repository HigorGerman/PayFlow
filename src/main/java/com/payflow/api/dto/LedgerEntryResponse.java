package com.payflow.api.dto;

import com.payflow.domain.enums.LedgerEntryType;
import com.payflow.domain.enums.LedgerOperationType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record LedgerEntryResponse(
        UUID entryId,
        LedgerEntryType entryType,
        LedgerOperationType operationType,
        BigDecimal amount,
        BigDecimal balanceAfter,
        UUID referenceId,
        String counterpartyName,
        String description,
        boolean refundable,
        boolean refunded,
        Instant createdAt
) {
}
