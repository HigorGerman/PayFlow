package com.payflow.api.controller;

import com.payflow.api.dto.CreateTransferRequest;
import com.payflow.api.dto.TransferResponse;
import com.payflow.domain.exception.InvalidRequestException;
import com.payflow.ratelimit.RateLimiterService;
import com.payflow.security.JwtTokenService;
import com.payflow.service.TransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/transfers")
@Tag(name = "Transferências", description = "Transferências financeiras atômicas, idempotentes e estornos")
public class TransferController {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final String IDEMPOTENT_REPLAYED_HEADER = "X-Idempotent-Replayed";

    private final TransferService transferService;
    private final RateLimiterService rateLimiterService;

    public TransferController(TransferService transferService,
                              RateLimiterService rateLimiterService) {
        this.transferService = transferService;
        this.rateLimiterService = rateLimiterService;
    }

    @PostMapping
    @Operation(summary = "Realiza transferência a partir do usuário autenticado no JWT (por chave ou UUID)")
    public ResponseEntity<TransferResponse> createTransfer(
            @Parameter(
                    name = IDEMPOTENCY_KEY_HEADER,
                    in = ParameterIn.HEADER,
                    required = true,
                    description = "Chave UUID única para garantir idempotência da requisição",
                    example = "550e8400-e29b-41d4-a716-446655440000"
            )
            @RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = false) String rawIdempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateTransferRequest request
    ) {
        UUID authenticatedPayerId = JwtTokenService.extractAuthenticatedUserId(jwt);
        rateLimiterService.enforceTransferLimit(authenticatedPayerId);

        UUID idempotencyKey = parseIdempotencyKey(rawIdempotencyKey);
        TransferService.TransferResult result = transferService.transfer(authenticatedPayerId, idempotencyKey, request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .header(IDEMPOTENT_REPLAYED_HEADER, Boolean.toString(result.idempotentReplay()))
                .body(result.response());
    }

    @PostMapping("/{id}/refund")
    @Operation(summary = "Estorna uma transferência recebida (apenas pelo destinatário original, uma única vez)")
    public ResponseEntity<TransferResponse> refundTransfer(
            @PathVariable("id") UUID transferId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID authenticatedUserId = JwtTokenService.extractAuthenticatedUserId(jwt);
        TransferResponse refund = transferService.refundTransfer(authenticatedUserId, transferId);
        return ResponseEntity.ok(refund);
    }

    private UUID parseIdempotencyKey(String rawIdempotencyKey) {
        if (rawIdempotencyKey == null || rawIdempotencyKey.isBlank()) {
            throw new InvalidRequestException(
                    "MISSING_IDEMPOTENCY_KEY",
                    "O cabeçalho HTTP 'Idempotency-Key' (UUID) é obrigatório."
            );
        }
        try {
            return UUID.fromString(rawIdempotencyKey.trim());
        } catch (IllegalArgumentException ex) {
            throw new InvalidRequestException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "O cabeçalho HTTP 'Idempotency-Key' deve conter um UUID válido."
            );
        }
    }
}
