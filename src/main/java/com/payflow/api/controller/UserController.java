package com.payflow.api.controller;

import com.payflow.api.dto.CreateUserRequest;
import com.payflow.api.dto.LedgerEntryResponse;
import com.payflow.api.dto.PageResponse;
import com.payflow.api.dto.TransferHistoryItemResponse;
import com.payflow.api.dto.UserLookupResponse;
import com.payflow.api.dto.UserResponse;
import com.payflow.api.dto.WalletResponse;
import com.payflow.domain.exception.ForbiddenOperationException;
import com.payflow.domain.exception.InvalidRequestException;
import com.payflow.security.JwtTokenService;
import com.payflow.service.LedgerService;
import com.payflow.service.TransferService;
import com.payflow.service.UserService;
import com.payflow.service.WalletService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Usuários & Ledger", description = "Cadastro de usuários, busca por chave, saldo, transferências e extrato contábil imutável (Ledger)")
public class UserController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_TRANSFER_SORTS = Set.of("createdAt", "amount", "status");
    private static final Set<String> ALLOWED_LEDGER_SORTS = Set.of("createdAt", "amount", "operationType", "entryType");

    private final UserService userService;
    private final WalletService walletService;
    private final TransferService transferService;
    private final LedgerService ledgerService;

    public UserController(UserService userService,
                          WalletService walletService,
                          TransferService transferService,
                          LedgerService ledgerService) {
        this.userService = userService;
        this.walletService = walletService;
        this.transferService = transferService;
        this.ledgerService = ledgerService;
    }

    @PostMapping
    @SecurityRequirements
    @Operation(summary = "Cadastra usuário (COMMON ou MERCHANT) e cria carteira automaticamente")
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        UserResponse created = userService.createUser(request);
        URI location = URI.create("/api/v1/users/" + created.id() + "/wallet");
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/lookup")
    @Operation(summary = "Busca dados públicos do destinatário por chave (e-mail ou CPF/CNPJ)")
    public ResponseEntity<UserLookupResponse> lookupByKey(@RequestParam("key") String key) {
        return ResponseEntity.ok(userService.lookupRecipientByKey(key));
    }

    @GetMapping("/{id}/wallet")
    @Operation(summary = "Consulta saldo atual da carteira do usuário autenticado")
    public ResponseEntity<WalletResponse> getUserWallet(
            @PathVariable("id") UUID userId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        assertOwner(jwt, userId);
        return ResponseEntity.ok(walletService.getWalletByUserId(userId));
    }

    @GetMapping("/{id}/transfers")
    @Operation(summary = "Lista extrato paginado de transferências e estornos do usuário autenticado")
    public ResponseEntity<PageResponse<TransferHistoryItemResponse>> listUserTransfers(
            @PathVariable("id") UUID userId,
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        assertOwner(jwt, userId);
        Pageable sanitized = sanitizePageable(pageable, ALLOWED_TRANSFER_SORTS);
        return ResponseEntity.ok(transferService.listUserTransfers(userId, sanitized));
    }

    @GetMapping("/{id}/ledger")
    @Operation(summary = "Lista razão contábil imutável (partidas dobradas: depósitos, transferências e estornos com saldo resultante)")
    public ResponseEntity<PageResponse<LedgerEntryResponse>> listUserLedger(
            @PathVariable("id") UUID userId,
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        assertOwner(jwt, userId);
        Pageable sanitized = sanitizePageable(pageable, ALLOWED_LEDGER_SORTS);
        return ResponseEntity.ok(ledgerService.listUserLedger(userId, sanitized));
    }

    private void assertOwner(Jwt jwt, UUID requestedUserId) {
        UUID authenticatedUserId = JwtTokenService.extractAuthenticatedUserId(jwt);
        if (!authenticatedUserId.equals(requestedUserId)) {
            throw new ForbiddenOperationException(
                    "FORBIDDEN_ACCOUNT_ACCESS",
                    "Você só tem permissão para consultar dados da sua própria conta."
            );
        }
    }

    private Pageable sanitizePageable(Pageable pageable, Set<String> allowedProperties) {
        if (pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw new InvalidRequestException(
                    "INVALID_PAGE_SIZE",
                    "O tamanho da página (size) não pode exceder " + MAX_PAGE_SIZE + "."
            );
        }
        for (Sort.Order order : pageable.getSort()) {
            if (!allowedProperties.contains(order.getProperty())) {
                throw new InvalidRequestException(
                        "INVALID_SORT_PROPERTY",
                        "Campo de ordenação inválido: '" + order.getProperty() + "'."
                );
            }
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());
    }
}
