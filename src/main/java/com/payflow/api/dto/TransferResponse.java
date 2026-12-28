package com.payflow.api.dto;

import com.payflow.domain.enums.TransferStatus;
import com.payflow.domain.enums.TransferType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransferResponse(
        UUID transferId,
        UUID payerId,
        UUID payeeId,
        BigDecimal amount,
        TransferStatus status,
        TransferType type,
        boolean refunded,
        UUID originalTransferId,
        UUID idempotencyKey,
        Instant createdAt
) {
}
