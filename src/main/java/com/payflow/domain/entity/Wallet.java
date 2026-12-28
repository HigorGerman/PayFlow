package com.payflow.domain.entity;

import com.payflow.domain.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallets")
public class Wallet {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @OneToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true, updatable = false)
    private User user;

    @Column(name = "balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Wallet() {
    }

    public Wallet(UUID id, User user, BigDecimal initialBalance, Instant updatedAt) {
        this.id = id;
        this.user = user;
        this.balance = initialBalance.setScale(2, RoundingMode.UNNECESSARY);
        this.updatedAt = updatedAt;
    }

    public void credit(BigDecimal amount, Instant now) {
        this.balance = this.balance.add(amount).setScale(2, RoundingMode.UNNECESSARY);
        this.updatedAt = now;
    }

    public void debit(BigDecimal amount, Instant now) {
        if (this.balance.compareTo(amount) < 0) {
            throw new BusinessRuleException(
                    "INSUFFICIENT_BALANCE",
                    "Saldo insuficiente",
                    "A carteira de origem não possui saldo suficiente para realizar a transferência."
            );
        }
        this.balance = this.balance.subtract(amount).setScale(2, RoundingMode.UNNECESSARY);
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
