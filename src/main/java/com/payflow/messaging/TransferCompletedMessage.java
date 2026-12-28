package com.payflow.messaging;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransferCompletedMessage(
        UUID eventId,
        UUID transferId,
        UUID payerId,
        String payerName,
        UUID payeeId,
        String payeeName,
        String payeeEmail,
        BigDecimal amount,
        String correlationId,
        Instant occurredAt
) {
}
