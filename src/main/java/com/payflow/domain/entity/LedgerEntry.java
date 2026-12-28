package com.payflow.domain.entity;

import com.payflow.domain.enums.LedgerEntryType;
import com.payflow.domain.enums.LedgerOperationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "wallet_id", nullable = false, updatable = false)
    private UUID walletId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, updatable = false, length = 20)
    private LedgerEntryType entryType;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation_type", nullable = false, updatable = false, length = 30)
    private LedgerOperationType operationType;

    @Column(name = "amount", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal balanceAfter;

    @Column(name = "reference_id", updatable = false)
    private UUID referenceId;

    @Column(name = "counterparty_name", updatable = false, length = 150)
    private String counterpartyName;

    @Column(name = "description", nullable = false, updatable = false, length = 255)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LedgerEntry() {
    }

    public LedgerEntry(UUID id,
                       UUID walletId,
                       UUID userId,
                       LedgerEntryType entryType,
                       LedgerOperationType operationType,
                       BigDecimal amount,
                       BigDecimal balanceAfter,
                       UUID referenceId,
                       String counterpartyName,
                       String description,
                       Instant createdAt) {
        this.id = id;
        this.walletId = walletId;
        this.userId = userId;
        this.entryType = entryType;
        this.operationType = operationType;
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.balanceAfter = balanceAfter.setScale(2, RoundingMode.UNNECESSARY);
        this.referenceId = referenceId;
        this.counterpartyName = counterpartyName;
        this.description = description;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getWalletId() {
        return walletId;
    }

    public UUID getUserId() {
        return userId;
    }

    public LedgerEntryType getEntryType() {
        return entryType;
    }

    public LedgerOperationType getOperationType() {
        return operationType;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public UUID getReferenceId() {
        return referenceId;
    }

    public String getCounterpartyName() {
        return counterpartyName;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
