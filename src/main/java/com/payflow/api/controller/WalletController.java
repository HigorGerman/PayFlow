package com.payflow.api.controller;

import com.payflow.api.dto.DepositRequest;
import com.payflow.api.dto.WalletResponse;
import com.payflow.domain.exception.ForbiddenOperationException;
import com.payflow.security.JwtTokenService;
import com.payflow.service.WalletService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/wallets")
@Tag(name = "Carteiras", description = "Operações diretas em carteiras digitais (simulação de depósito)")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PostMapping("/{userId}/deposit")
    @Operation(summary = "Adiciona saldo na carteira do usuário autenticado")
    public ResponseEntity<WalletResponse> deposit(
            @PathVariable("userId") UUID userId,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody DepositRequest request
    ) {
        UUID authenticatedUserId = JwtTokenService.extractAuthenticatedUserId(jwt);
        if (!authenticatedUserId.equals(userId)) {
            throw new ForbiddenOperationException(
                    "FORBIDDEN_ACCOUNT_ACCESS",
                    "Você só pode realizar depósitos na sua própria carteira."
            );
        }
        return ResponseEntity.ok(walletService.deposit(userId, request));
    }
}
