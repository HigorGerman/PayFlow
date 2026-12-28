package com.payflow.api.dto;

import com.payflow.domain.enums.TransferDirection;
import com.payflow.domain.enums.TransferStatus;
import com.payflow.domain.enums.TransferType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransferHistoryItemResponse(
        UUID transferId,
        TransferDirection direction,
        TransferType type,
        boolean refunded,
        Instant refundedAt,
        UUID originalTransferId,
        UUID payerId,
        String payerName,
        UUID payeeId,
        String payeeName,
        BigDecimal amount,
        TransferStatus status,
        Instant createdAt
) {
}
