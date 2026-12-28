package com.payflow.service;

import com.payflow.api.dto.DepositRequest;
import com.payflow.api.dto.WalletResponse;
import com.payflow.domain.entity.Wallet;
import com.payflow.domain.exception.ResourceNotFoundException;
import com.payflow.observability.PayFlowMetrics;
import com.payflow.repository.WalletRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
public class WalletService {

    private final WalletRepository walletRepository;
    private final LedgerService ledgerService;
    private final PayFlowMetrics metrics;

    public WalletService(WalletRepository walletRepository,
                         LedgerService ledgerService,
                         PayFlowMetrics metrics) {
        this.walletRepository = walletRepository;
        this.ledgerService = ledgerService;
        this.metrics = metrics;
    }

    @Transactional(readOnly = true)
    public WalletResponse getWalletByUserId(UUID userId) {
        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "WALLET_NOT_FOUND",
                        "Carteira não encontrada para o usuário " + userId + "."
                ));
        return toResponse(wallet);
    }

    @Transactional
    public WalletResponse deposit(UUID userId, DepositRequest request) {
        BigDecimal amount = MoneyValidator.requirePositiveAmount(request.amount(), "amount");
        Wallet wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "WALLET_NOT_FOUND",
                        "Carteira não encontrada para o usuário " + userId + "."
                ));
        Instant now = Instant.now();
        wallet.credit(amount, now);
        walletRepository.save(wallet);
        ledgerService.recordDeposit(wallet, amount, now);
        metrics.recordDeposit(amount);
        return toResponse(wallet);
    }

    private WalletResponse toResponse(Wallet wallet) {
        return new WalletResponse(
                wallet.getId(),
                wallet.getUser().getId(),
                wallet.getUser().getFullName(),
                wallet.getUser().getAccountType(),
                wallet.getBalance(),
                wallet.getUpdatedAt()
        );
    }
}
