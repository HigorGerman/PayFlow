package com.payflow.domain.entity;

import com.payflow.domain.enums.TransferStatus;
import com.payflow.domain.enums.TransferType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transfers")
public class Transfer {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "payer_id", nullable = false, updatable = false)
    private User payer;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "payee_id", nullable = false, updatable = false)
    private User payee;

    @Column(name = "amount", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false)
    private UUID idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TransferStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private TransferType type;

    @Column(name = "refunded", nullable = false)
    private boolean refunded;

    @Column(name = "refunded_at")
    private Instant refundedAt;

    @Column(name = "original_transfer_id", unique = true, updatable = false)
    private UUID originalTransferId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Transfer() {
    }

    public Transfer(UUID id,
                    User payer,
                    User payee,
                    BigDecimal amount,
                    UUID idempotencyKey,
                    TransferStatus status,
                    Instant createdAt) {
        this(id, payer, payee, amount, idempotencyKey, status, TransferType.TRANSFER, false, null, null, createdAt);
    }

    public Transfer(UUID id,
                    User payer,
                    User payee,
                    BigDecimal amount,
                    UUID idempotencyKey,
                    TransferStatus status,
                    TransferType type,
                    boolean refunded,
                    Instant refundedAt,
                    UUID originalTransferId,
                    Instant createdAt) {
        this.id = id;
        this.payer = payer;
        this.payee = payee;
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.idempotencyKey = idempotencyKey;
        this.status = status;
        this.type = type;
        this.refunded = refunded;
        this.refundedAt = refundedAt;
        this.originalTransferId = originalTransferId;
        this.createdAt = createdAt;
    }

    public static Transfer createRefund(UUID id,
                                        User refundingUser,
                                        User originalPayer,
                                        BigDecimal amount,
                                        UUID idempotencyKey,
                                        UUID originalTransferId,
                                        Instant createdAt) {
        return new Transfer(
                id,
                refundingUser,
                originalPayer,
                amount,
                idempotencyKey,
                TransferStatus.COMPLETED,
                TransferType.REFUND,
                false,
                null,
                originalTransferId,
                createdAt
        );
    }

    public void markRefunded(Instant now) {
        this.refunded = true;
        this.refundedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public User getPayer() {
        return payer;
    }

    public User getPayee() {
        return payee;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    public TransferStatus getStatus() {
        return status;
    }

    public TransferType getType() {
        return type;
    }

    public boolean isRefunded() {
        return refunded;
    }

    public Instant getRefundedAt() {
        return refundedAt;
    }

    public UUID getOriginalTransferId() {
        return originalTransferId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
