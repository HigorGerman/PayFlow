package com.payflow.service;

import com.payflow.api.dto.CreateUserRequest;
import com.payflow.api.dto.UserLookupResponse;
import com.payflow.api.dto.UserResponse;
import com.payflow.config.PayFlowProperties;
import com.payflow.domain.entity.User;
import com.payflow.domain.entity.Wallet;
import com.payflow.domain.exception.DuplicateResourceException;
import com.payflow.domain.exception.InvalidRequestException;
import com.payflow.domain.exception.ResourceNotFoundException;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final LedgerService ledgerService;
    private final PasswordEncoder passwordEncoder;
    private final PayFlowProperties properties;
    private final TransactionTemplate transactionTemplate;

    public UserService(UserRepository userRepository,
                       WalletRepository walletRepository,
                       LedgerService ledgerService,
                       PasswordEncoder passwordEncoder,
                       PayFlowProperties properties,
                       TransactionTemplate transactionTemplate) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.ledgerService = ledgerService;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
    }

    public UserResponse createUser(CreateUserRequest request) {
        String normalizedDocument = normalizeAndValidateDocument(request.document());
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        String normalizedName = request.fullName().trim();
        BigDecimal initialBalance = resolveInitialBalance(request.initialBalance());

        try {
            return transactionTemplate.execute(status -> {
                if (userRepository.existsByDocument(normalizedDocument)) {
                    throw new DuplicateResourceException(
                            "DUPLICATE_DOCUMENT",
                            "Já existe um usuário cadastrado com o CPF/CNPJ informado."
                    );
                }
                if (userRepository.existsByEmail(normalizedEmail)) {
                    throw new DuplicateResourceException(
                            "DUPLICATE_EMAIL",
                            "Já existe um usuário cadastrado com o e-mail informado."
                    );
                }

                Instant now = Instant.now();
                User user = new User(
                        UUID.randomUUID(),
                        normalizedName,
                        normalizedDocument,
                        normalizedEmail,
                        passwordEncoder.encode(request.password()),
                        request.accountType(),
                        now
                );
                userRepository.save(user);

                Wallet wallet = new Wallet(
                        UUID.randomUUID(),
                        user,
                        initialBalance,
                        now
                );
                walletRepository.saveAndFlush(wallet);
                ledgerService.recordInitialBalance(wallet, initialBalance, now);

                return new UserResponse(
                        user.getId(),
                        user.getFullName(),
                        user.getDocument(),
                        user.getEmail(),
                        user.getAccountType(),
                        wallet.getId(),
                        wallet.getBalance(),
                        user.getCreatedAt()
                );
            });
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException(
                    "DUPLICATE_USER_CREDENTIALS",
                    "CPF/CNPJ ou e-mail já cadastrados para outro usuário."
            );
        }
    }

    @Transactional(readOnly = true)
    public UserLookupResponse lookupRecipientByKey(String rawKey) {
        User user = resolveUserByKey(rawKey);
        return new UserLookupResponse(
                user.getId(),
                user.getFullName(),
                maskDocument(user.getDocument()),
                user.getAccountType()
        );
    }

    @Transactional(readOnly = true)
    public User resolveUserByKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new InvalidRequestException(
                    "INVALID_LOOKUP_KEY",
                    "Informe uma chave válida (e-mail ou CPF/CNPJ)."
            );
        }
        String trimmed = rawKey.trim();
        if (trimmed.contains("@")) {
            String normalizedEmail = trimmed.toLowerCase(Locale.ROOT);
            return userRepository.findByEmail(normalizedEmail)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "RECIPIENT_NOT_FOUND",
                            "Nenhum usuário encontrado para o e-mail informado."
                    ));
        }

        String digits = trimmed.replaceAll("[.\\-/\\s]", "");
        if (!digits.matches("^(\\d{11}|\\d{14})$")) {
            throw new InvalidRequestException(
                    "INVALID_LOOKUP_KEY",
                    "Chave inválida. Informe um e-mail válido, CPF (11 dígitos) ou CNPJ (14 dígitos)."
            );
        }
        return userRepository.findByDocument(digits)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "RECIPIENT_NOT_FOUND",
                        "Nenhum usuário encontrado para o CPF/CNPJ informado."
                ));
    }

    private String maskDocument(String digits) {
        if (digits == null) {
            return "***";
        }
        if (digits.length() == 11) {
            return "***." + digits.substring(3, 6) + "." + digits.substring(6, 9) + "-**";
        }
        if (digits.length() == 14) {
            return digits.substring(0, 2) + ".***." + digits.substring(5, 8) + "/" + digits.substring(8, 12) + "-**";
        }
        return "***";
    }

    private String normalizeAndValidateDocument(String rawDocument) {
        if (rawDocument == null || rawDocument.isBlank()) {
            throw new InvalidRequestException("INVALID_DOCUMENT", "O CPF ou CNPJ é obrigatório.");
        }
        String digits = rawDocument.trim().replaceAll("[.\\-/\\s]", "");
        if (!digits.matches("^(\\d{11}|\\d{14})$")) {
            throw new InvalidRequestException(
                    "INVALID_DOCUMENT",
                    "O documento deve conter 11 dígitos (CPF) ou 14 dígitos (CNPJ)."
            );
        }
        return digits;
    }

    private BigDecimal resolveInitialBalance(BigDecimal requested) {
        if (requested == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        }
        BigDecimal normalized = MoneyValidator.requireNonNegativeAmount(requested, "initialBalance");
        if (normalized.compareTo(BigDecimal.ZERO) > 0 && !properties.wallet().allowInitialBalance()) {
            throw new InvalidRequestException(
                    "INITIAL_BALANCE_DISABLED",
                    "Saldo inicial diferente de zero é permitido apenas em ambiente de desenvolvimento/testes."
            );
        }
        return normalized;
    }
}
