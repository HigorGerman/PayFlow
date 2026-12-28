package com.payflow.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.api.dto.TransferResponse;
import com.payflow.domain.entity.IdempotencyRecord;
import com.payflow.domain.entity.OutboxEvent;
import com.payflow.domain.entity.Transfer;
import com.payflow.domain.entity.User;
import com.payflow.domain.entity.Wallet;
import com.payflow.domain.enums.TransferStatus;
import com.payflow.domain.enums.TransferType;
import com.payflow.domain.exception.BusinessRuleException;
import com.payflow.domain.exception.ForbiddenOperationException;
import com.payflow.domain.exception.IdempotencyConflictException;
import com.payflow.domain.exception.ResourceNotFoundException;
import com.payflow.integration.authorizer.TransferAuthorizer;
import com.payflow.messaging.OutboxCreatedApplicationEvent;
import com.payflow.messaging.TransferCompletedMessage;
import com.payflow.observability.CorrelationIdFilter;
import com.payflow.observability.PayFlowMetrics;
import com.payflow.repository.IdempotencyRecordRepository;
import com.payflow.repository.OutboxEventRepository;
import com.payflow.repository.TransferRepository;
import com.payflow.repository.WalletRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

@Service
public class TransferExecutionService {

    private final WalletRepository walletRepository;
    private final TransferRepository transferRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final LedgerService ledgerService;
    private final TransferAuthorizer transferAuthorizer;
    private final ApplicationEventPublisher eventPublisher;
    private final PayFlowMetrics metrics;
    private final ObjectMapper objectMapper;

    public TransferExecutionService(WalletRepository walletRepository,
                                    TransferRepository transferRepository,
                                    IdempotencyRecordRepository idempotencyRecordRepository,
                                    OutboxEventRepository outboxEventRepository,
                                    LedgerService ledgerService,
                                    TransferAuthorizer transferAuthorizer,
                                    ApplicationEventPublisher eventPublisher,
                                    PayFlowMetrics metrics,
                                    ObjectMapper objectMapper) {
        this.walletRepository = walletRepository;
        this.transferRepository = transferRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.ledgerService = ledgerService;
        this.transferAuthorizer = transferAuthorizer;
        this.eventPublisher = eventPublisher;
        this.metrics = metrics;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public TransferResponse executeAtomicTransfer(UUID idempotencyKey,
                                                  UUID payerId,
                                                  UUID payeeId,
                                                  BigDecimal amount) {
        if (payerId.equals(payeeId)) {
            throw new BusinessRuleException(
                    "SELF_TRANSFER_NOT_ALLOWED",
                    "Auto-transferência não permitida",
                    "Não é permitido realizar transferência para a própria carteira."
            );
        }

        // Deterministic lock ordering by userId avoids deadlocks under bidirectional concurrent transfers
        UUID firstLockUserId = payerId.compareTo(payeeId) < 0 ? payerId : payeeId;
        UUID secondLockUserId = payerId.compareTo(payeeId) < 0 ? payeeId : payerId;

        Wallet firstLocked = lockWalletOrThrow(firstLockUserId);
        Wallet secondLocked = lockWalletOrThrow(secondLockUserId);

        Wallet payerWallet = firstLockUserId.equals(payerId) ? firstLocked : secondLocked;
        Wallet payeeWallet = firstLockUserId.equals(payeeId) ? firstLocked : secondLocked;

        User payer = payerWallet.getUser();
        User payee = payeeWallet.getUser();

        if (!payer.canSendTransfer()) {
            throw new BusinessRuleException(
                    "MERCHANT_CANNOT_TRANSFER",
                    "Operação não permitida para lojista",
                    "Contas do tipo MERCHANT podem apenas receber transferências e não estão autorizadas a enviar valores."
            );
        }

        if (payerWallet.getBalance().compareTo(amount) < 0) {
            throw new BusinessRuleException(
                    "INSUFFICIENT_BALANCE",
                    "Saldo insuficiente",
                    "A carteira de origem não possui saldo suficiente para realizar a transferência."
            );
        }

        // RN06: External authorization check before mutating balances
        transferAuthorizer.authorize(payerId, payeeId, amount);

        Instant now = Instant.now();
        payerWallet.debit(amount, now);
        payeeWallet.credit(amount, now);
        walletRepository.save(payerWallet);
        walletRepository.save(payeeWallet);

        Transfer transfer = new Transfer(
                UUID.randomUUID(),
                payer,
                payee,
                amount,
                idempotencyKey,
                TransferStatus.COMPLETED,
                now
        );
        transferRepository.save(transfer);

        // Append immutable double-entry bookkeeping rows (DEBIT payer + CREDIT payee)
        ledgerService.recordTransferDoubleEntry(transfer, payerWallet, payeeWallet, now);

        TransferResponse response = toTransferResponse(transfer);

        IdempotencyRecord idempotencyRecord = idempotencyRecordRepository.findById(idempotencyKey)
                .orElseThrow(() -> new IdempotencyConflictException(
                        "IDEMPOTENCY_STATE_MISSING",
                        "Registro de idempotência não encontrado durante a confirmação da transação."
                ));
        idempotencyRecord.markCompleted(HttpStatus.CREATED.value(), serializeJson(response), now);
        idempotencyRecordRepository.save(idempotencyRecord);

        enqueueNotificationOutbox(transfer, payer, payee, "TRANSFER_COMPLETED", now);
        metrics.recordTransferCompleted(TransferType.TRANSFER, amount);
        return response;
    }

    @Transactional
    public TransferResponse executeAtomicRefund(UUID originalTransferId, UUID authenticatedUserId) {
        Transfer original = transferRepository.findByIdForUpdate(originalTransferId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "TRANSFER_NOT_FOUND",
                        "Transferência não encontrada para o identificador " + originalTransferId + "."
                ));

        if (original.getType() == TransferType.REFUND) {
            throw new BusinessRuleException(
                    "CANNOT_REFUND_A_REFUND",
                    "Estorno não permitido",
                    "Não é possível estornar uma transação que já representa um estorno."
            );
        }

        if (!original.getPayee().getId().equals(authenticatedUserId)) {
            throw new ForbiddenOperationException(
                    "REFUND_ONLY_BY_PAYEE",
                    "Apenas o destinatário original que recebeu a transferência pode realizar o estorno."
            );
        }

        if (original.isRefunded()) {
            throw new BusinessRuleException(
                    "TRANSFER_ALREADY_REFUNDED",
                    "Transferência já estornada",
                    "Esta transferência já foi estornada anteriormente e só pode ser estornada uma única vez."
            );
        }

        UUID refundingUserId = original.getPayee().getId();
        UUID originalPayerId = original.getPayer().getId();

        // Deterministic UUID lock ordering prevents deadlocks with concurrent transfers
        UUID firstLockUserId = refundingUserId.compareTo(originalPayerId) < 0 ? refundingUserId : originalPayerId;
        UUID secondLockUserId = refundingUserId.compareTo(originalPayerId) < 0 ? originalPayerId : refundingUserId;

        Wallet firstLocked = lockWalletOrThrow(firstLockUserId);
        Wallet secondLocked = lockWalletOrThrow(secondLockUserId);

        Wallet refundingWallet = firstLockUserId.equals(refundingUserId) ? firstLocked : secondLocked;
        Wallet originalPayerWallet = firstLockUserId.equals(originalPayerId) ? firstLocked : secondLocked;

        BigDecimal amount = original.getAmount();
        if (refundingWallet.getBalance().compareTo(amount) < 0) {
            throw new BusinessRuleException(
                    "INSUFFICIENT_BALANCE",
                    "Saldo insuficiente para estorno",
                    "Sua carteira não possui saldo suficiente para devolver o valor desta transferência."
            );
        }

        Instant now = Instant.now();
        refundingWallet.debit(amount, now);
        originalPayerWallet.credit(amount, now);
        walletRepository.save(refundingWallet);
        walletRepository.save(originalPayerWallet);

        original.markRefunded(now);
        transferRepository.save(original);

        UUID deterministicRefundKey = UUID.nameUUIDFromBytes(
                ("REFUND:" + original.getId()).getBytes(StandardCharsets.UTF_8)
        );
        Transfer refundRecord = Transfer.createRefund(
                UUID.randomUUID(),
                refundingWallet.getUser(),
                originalPayerWallet.getUser(),
                amount,
                deterministicRefundKey,
                original.getId(),
                now
        );
        transferRepository.saveAndFlush(refundRecord);

        // Append immutable double-entry bookkeeping rows for the refund
        ledgerService.recordRefundDoubleEntry(refundRecord, refundingWallet, originalPayerWallet, now);

        enqueueNotificationOutbox(
                refundRecord,
                refundingWallet.getUser(),
                originalPayerWallet.getUser(),
                "TRANSFER_REFUNDED",
                now
        );

        metrics.recordTransferCompleted(TransferType.REFUND, amount);
        return toTransferResponse(refundRecord);
    }

    private void enqueueNotificationOutbox(Transfer transfer,
                                           User sender,
                                           User recipient,
                                           String eventType,
                                           Instant now) {
        UUID outboxId = UUID.randomUUID();
        String correlationId = CorrelationIdFilter.currentOrNewCorrelationId();
        TransferCompletedMessage message = new TransferCompletedMessage(
                outboxId,
                transfer.getId(),
                sender.getId(),
                sender.getFullName(),
                recipient.getId(),
                recipient.getFullName(),
                recipient.getEmail(),
                transfer.getAmount(),
                correlationId,
                now
        );
        OutboxEvent outboxEvent = new OutboxEvent(
                outboxId,
                "TRANSFER",
                transfer.getId(),
                eventType,
                serializeJson(message),
                now
        );
        outboxEventRepository.save(outboxEvent);
        eventPublisher.publishEvent(new OutboxCreatedApplicationEvent(outboxId));
    }

    private TransferResponse toTransferResponse(Transfer transfer) {
        return new TransferResponse(
                transfer.getId(),
                transfer.getPayer().getId(),
                transfer.getPayee().getId(),
                transfer.getAmount(),
                transfer.getStatus(),
                transfer.getType(),
                transfer.isRefunded(),
                transfer.getOriginalTransferId(),
                transfer.getIdempotencyKey(),
                transfer.getCreatedAt()
        );
    }

    private Wallet lockWalletOrThrow(UUID userId) {
        return walletRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "USER_OR_WALLET_NOT_FOUND",
                        "Usuário ou carteira não encontrado para o identificador " + userId + "."
                ));
    }

    private String serializeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Falha ao serializar payload transacional.", ex);
        }
    }
}
