package com.payflow.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.api.dto.CreateTransferRequest;
import com.payflow.api.dto.PageResponse;
import com.payflow.api.dto.TransferHistoryItemResponse;
import com.payflow.api.dto.TransferResponse;
import com.payflow.domain.entity.IdempotencyRecord;
import com.payflow.domain.entity.Transfer;
import com.payflow.domain.entity.User;
import com.payflow.domain.enums.IdempotencyStatus;
import com.payflow.domain.enums.TransferDirection;
import com.payflow.domain.exception.BusinessRuleException;
import com.payflow.domain.exception.ForbiddenOperationException;
import com.payflow.domain.exception.IdempotencyConflictException;
import com.payflow.domain.exception.InvalidRequestException;
import com.payflow.domain.exception.PayFlowException;
import com.payflow.domain.exception.ResourceNotFoundException;
import com.payflow.observability.PayFlowMetrics;
import com.payflow.repository.TransferRepository;
import com.payflow.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransferService {

    private final IdempotencyCoordinator idempotencyCoordinator;
    private final TransferExecutionService transferExecutionService;
    private final TransferRepository transferRepository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final PayFlowMetrics metrics;
    private final ObjectMapper objectMapper;

    public TransferService(IdempotencyCoordinator idempotencyCoordinator,
                           TransferExecutionService transferExecutionService,
                           TransferRepository transferRepository,
                           UserRepository userRepository,
                           UserService userService,
                           PayFlowMetrics metrics,
                           ObjectMapper objectMapper) {
        this.idempotencyCoordinator = idempotencyCoordinator;
        this.transferExecutionService = transferExecutionService;
        this.transferRepository = transferRepository;
        this.userRepository = userRepository;
        this.userService = userService;
        this.metrics = metrics;
        this.objectMapper = objectMapper;
    }

    public record TransferResult(TransferResponse response, boolean idempotentReplay) {
    }

    public TransferResult transfer(UUID authenticatedPayerId, UUID idempotencyKey, CreateTransferRequest request) {
        return metrics.transferExecutionTimer().record(() -> {
            try {
                return doTransfer(authenticatedPayerId, idempotencyKey, request);
            } catch (PayFlowException ex) {
                metrics.recordTransferRejected(ex.getErrorCode());
                throw ex;
            }
        });
    }

    private TransferResult doTransfer(UUID authenticatedPayerId, UUID idempotencyKey, CreateTransferRequest request) {
        if (request.payerId() != null && !request.payerId().equals(authenticatedPayerId)) {
            throw new ForbiddenOperationException(
                    "PAYER_TOKEN_MISMATCH",
                    "O payerId informado no corpo da requisição não corresponde ao usuário autenticado no token JWT."
            );
        }

        UUID targetPayeeId = resolveTargetPayeeId(request);
        BigDecimal normalizedAmount = MoneyValidator.requirePositiveAmount(request.amount(), "amount");

        if (authenticatedPayerId.equals(targetPayeeId)) {
            throw new BusinessRuleException(
                    "SELF_TRANSFER_NOT_ALLOWED",
                    "Auto-transferência não permitida",
                    "Não é permitido realizar transferência para a própria carteira."
            );
        }

        String requestHash = computeRequestHash(authenticatedPayerId, targetPayeeId, normalizedAmount);

        Optional<IdempotencyRecord> existing = idempotencyCoordinator.findExisting(idempotencyKey);
        if (existing.isPresent()) {
            return resolveExistingIdempotencyRecord(existing.get(), requestHash);
        }

        try {
            idempotencyCoordinator.insertProcessing(idempotencyKey, requestHash);
        } catch (DataIntegrityViolationException ex) {
            IdempotencyRecord concurrentRecord = idempotencyCoordinator.findExisting(idempotencyKey)
                    .orElseThrow(() -> new IdempotencyConflictException(
                            "IDEMPOTENCY_IN_PROGRESS",
                            "Já existe uma requisição em processamento com esta Idempotency-Key."
                    ));
            return resolveExistingIdempotencyRecord(concurrentRecord, requestHash);
        }

        try {
            TransferResponse response = transferExecutionService.executeAtomicTransfer(
                    idempotencyKey,
                    authenticatedPayerId,
                    targetPayeeId,
                    normalizedAmount
            );
            return new TransferResult(response, false);
        } catch (RuntimeException ex) {
            idempotencyCoordinator.releaseIfProcessing(idempotencyKey);
            throw ex;
        }
    }

    public TransferResponse refundTransfer(UUID authenticatedUserId, UUID transferId) {
        try {
            return transferExecutionService.executeAtomicRefund(transferId, authenticatedUserId);
        } catch (PayFlowException ex) {
            metrics.recordTransferRejected(ex.getErrorCode());
            throw ex;
        } catch (DataIntegrityViolationException ex) {
            metrics.recordTransferRejected("TRANSFER_ALREADY_REFUNDED");
            throw new BusinessRuleException(
                    "TRANSFER_ALREADY_REFUNDED",
                    "Transferência já estornada",
                    "Esta transferência já foi estornada anteriormente."
            );
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<TransferHistoryItemResponse> listUserTransfers(UUID userId, Pageable pageable) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException(
                    "USER_NOT_FOUND",
                    "Usuário não encontrado para o identificador " + userId + "."
            );
        }

        Page<TransferHistoryItemResponse> page = transferRepository.findAllByUserId(userId, pageable)
                .map(transfer -> toHistoryItem(userId, transfer));
        return PageResponse.from(page);
    }

    private UUID resolveTargetPayeeId(CreateTransferRequest request) {
        boolean hasKey = request.payeeKey() != null && !request.payeeKey().isBlank();
        if (hasKey) {
            User resolved = userService.resolveUserByKey(request.payeeKey());
            if (request.payeeId() != null && !request.payeeId().equals(resolved.getId())) {
                throw new InvalidRequestException(
                        "PAYEE_MISMATCH",
                        "Os campos 'payeeId' e 'payeeKey' apontam para destinatários diferentes."
                );
            }
            return resolved.getId();
        }
        if (request.payeeId() != null) {
            return request.payeeId();
        }
        throw new InvalidRequestException(
                "MISSING_PAYEE",
                "Informe o destinatário por chave ('payeeKey': e-mail ou CPF/CNPJ) ou por 'payeeId' (UUID)."
        );
    }

    private TransferResult resolveExistingIdempotencyRecord(IdempotencyRecord record, String requestHash) {
        if (!record.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException(
                    "IDEMPOTENCY_KEY_PAYLOAD_MISMATCH",
                    "A Idempotency-Key informada já foi utilizada com parâmetros de transferência diferentes."
            );
        }
        if (record.getStatus() == IdempotencyStatus.COMPLETED) {
            metrics.recordIdempotentReplay();
            TransferResponse savedResponse = deserializeResponse(record.getResponseBody());
            return new TransferResult(savedResponse, true);
        }
        throw new IdempotencyConflictException(
                "IDEMPOTENCY_IN_PROGRESS",
                "Já existe uma transferência em processamento para a Idempotency-Key informada."
        );
    }

    private TransferHistoryItemResponse toHistoryItem(UUID perspectiveUserId, Transfer transfer) {
        TransferDirection direction = transfer.getPayer().getId().equals(perspectiveUserId)
                ? TransferDirection.SENT
                : TransferDirection.RECEIVED;
        return new TransferHistoryItemResponse(
                transfer.getId(),
                direction,
                transfer.getType(),
                transfer.isRefunded(),
                transfer.getRefundedAt(),
                transfer.getOriginalTransferId(),
                transfer.getPayer().getId(),
                transfer.getPayer().getFullName(),
                transfer.getPayee().getId(),
                transfer.getPayee().getFullName(),
                transfer.getAmount(),
                transfer.getStatus(),
                transfer.getCreatedAt()
        );
    }

    private TransferResponse deserializeResponse(String json) {
        try {
            return objectMapper.readValue(json, TransferResponse.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Falha ao desserializar resposta idempotente salva.", ex);
        }
    }

    private String computeRequestHash(UUID payerId, UUID payeeId, BigDecimal amount) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String canonical = payerId + ":" + payeeId + ":" + amount.toPlainString();
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponível.", ex);
        }
    }
}
