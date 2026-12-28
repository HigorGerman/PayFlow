package com.payflow.service;

import com.payflow.api.dto.LedgerEntryResponse;
import com.payflow.api.dto.PageResponse;
import com.payflow.domain.entity.LedgerEntry;
import com.payflow.domain.entity.Transfer;
import com.payflow.domain.entity.Wallet;
import com.payflow.domain.enums.LedgerEntryType;
import com.payflow.domain.enums.LedgerOperationType;
import com.payflow.domain.exception.ResourceNotFoundException;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.TransferRepository;
import com.payflow.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class LedgerService {

    private final LedgerEntryRepository ledgerEntryRepository;
    private final TransferRepository transferRepository;
    private final UserRepository userRepository;

    public LedgerService(LedgerEntryRepository ledgerEntryRepository,
                         TransferRepository transferRepository,
                         UserRepository userRepository) {
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.transferRepository = transferRepository;
        this.userRepository = userRepository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInitialBalance(Wallet wallet, BigDecimal amount, Instant now) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        LedgerEntry entry = new LedgerEntry(
                UUID.randomUUID(),
                wallet.getId(),
                wallet.getUser().getId(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.INITIAL_BALANCE,
                amount,
                wallet.getBalance(),
                null,
                null,
                "Saldo inicial de abertura da carteira",
                now
        );
        ledgerEntryRepository.save(entry);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDeposit(Wallet wallet, BigDecimal amount, Instant now) {
        LedgerEntry entry = new LedgerEntry(
                UUID.randomUUID(),
                wallet.getId(),
                wallet.getUser().getId(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.DEPOSIT,
                amount,
                wallet.getBalance(),
                null,
                null,
                "Depósito em carteira digital",
                now
        );
        ledgerEntryRepository.save(entry);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordTransferDoubleEntry(Transfer transfer,
                                          Wallet payerWallet,
                                          Wallet payeeWallet,
                                          Instant now) {
        String payerName = payerWallet.getUser().getFullName();
        String payeeName = payeeWallet.getUser().getFullName();

        LedgerEntry debitEntry = new LedgerEntry(
                UUID.randomUUID(),
                payerWallet.getId(),
                payerWallet.getUser().getId(),
                LedgerEntryType.DEBIT,
                LedgerOperationType.TRANSFER,
                transfer.getAmount(),
                payerWallet.getBalance(),
                transfer.getId(),
                payeeName,
                "Transferência enviada para " + payeeName,
                now
        );

        LedgerEntry creditEntry = new LedgerEntry(
                UUID.randomUUID(),
                payeeWallet.getId(),
                payeeWallet.getUser().getId(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.TRANSFER,
                transfer.getAmount(),
                payeeWallet.getBalance(),
                transfer.getId(),
                payerName,
                "Transferência recebida de " + payerName,
                now
        );

        ledgerEntryRepository.saveAll(List.of(debitEntry, creditEntry));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordRefundDoubleEntry(Transfer refundTransfer,
                                        Wallet refundingWallet,
                                        Wallet originalPayerWallet,
                                        Instant now) {
        String refundingName = refundingWallet.getUser().getFullName();
        String originalPayerName = originalPayerWallet.getUser().getFullName();

        LedgerEntry debitEntry = new LedgerEntry(
                UUID.randomUUID(),
                refundingWallet.getId(),
                refundingWallet.getUser().getId(),
                LedgerEntryType.DEBIT,
                LedgerOperationType.REFUND,
                refundTransfer.getAmount(),
                refundingWallet.getBalance(),
                refundTransfer.getId(),
                originalPayerName,
                "Estorno devolvido para " + originalPayerName,
                now
        );

        LedgerEntry creditEntry = new LedgerEntry(
                UUID.randomUUID(),
                originalPayerWallet.getId(),
                originalPayerWallet.getUser().getId(),
                LedgerEntryType.CREDIT,
                LedgerOperationType.REFUND,
                refundTransfer.getAmount(),
                originalPayerWallet.getBalance(),
                refundTransfer.getId(),
                refundingName,
                "Estorno recebido de " + refundingName,
                now
        );

        ledgerEntryRepository.saveAll(List.of(debitEntry, creditEntry));
    }

    @Transactional(readOnly = true)
    public PageResponse<LedgerEntryResponse> listUserLedger(UUID userId, Pageable pageable) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException(
                    "USER_NOT_FOUND",
                    "Usuário não encontrado para o identificador " + userId + "."
            );
        }

        Page<LedgerEntry> page = ledgerEntryRepository.findByUserId(userId, pageable);

        List<UUID> referencedTransferIds = page.getContent().stream()
                .map(LedgerEntry::getReferenceId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<UUID, Transfer> transfersById = referencedTransferIds.isEmpty()
                ? Map.of()
                : transferRepository.findAllById(referencedTransferIds).stream()
                        .collect(Collectors.toMap(Transfer::getId, Function.identity()));

        Page<LedgerEntryResponse> mapped = page.map(entry -> {
            Transfer linkedTransfer = entry.getReferenceId() != null
                    ? transfersById.get(entry.getReferenceId())
                    : null;
            boolean isRefunded = linkedTransfer != null && linkedTransfer.isRefunded();
            boolean isRefundable = entry.getEntryType() == LedgerEntryType.CREDIT
                    && entry.getOperationType() == LedgerOperationType.TRANSFER
                    && linkedTransfer != null
                    && !linkedTransfer.isRefunded();

            return new LedgerEntryResponse(
                    entry.getId(),
                    entry.getEntryType(),
                    entry.getOperationType(),
                    entry.getAmount(),
                    entry.getBalanceAfter(),
                    entry.getReferenceId(),
                    entry.getCounterpartyName(),
                    entry.getDescription(),
                    isRefundable,
                    isRefunded,
                    entry.getCreatedAt()
            );
        });

        return PageResponse.from(mapped);
    }
}
