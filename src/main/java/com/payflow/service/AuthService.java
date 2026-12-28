package com.payflow.service;

import com.payflow.api.dto.AuthLoginResponse;
import com.payflow.api.dto.LoginRequest;
import com.payflow.api.dto.UserResponse;
import com.payflow.domain.entity.User;
import com.payflow.domain.entity.Wallet;
import com.payflow.domain.exception.UnauthorizedException;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.security.JwtTokenService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    public AuthService(UserRepository userRepository,
                       WalletRepository walletRepository,
                       PasswordEncoder passwordEncoder,
                       JwtTokenService jwtTokenService) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
    }

    @Transactional(readOnly = true)
    public AuthLoginResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(this::invalidCredentials);

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw invalidCredentials();
        }

        Wallet wallet = walletRepository.findByUserId(user.getId())
                .orElseThrow(this::invalidCredentials);

        JwtTokenService.IssuedToken issued = jwtTokenService.issueToken(user);

        UserResponse userResponse = new UserResponse(
                user.getId(),
                user.getFullName(),
                user.getDocument(),
                user.getEmail(),
                user.getAccountType(),
                wallet.getId(),
                wallet.getBalance(),
                user.getCreatedAt()
        );

        return new AuthLoginResponse(
                issued.token(),
                "Bearer",
                issued.expiresInSeconds(),
                userResponse
        );
    }

    private UnauthorizedException invalidCredentials() {
        return new UnauthorizedException(
                "INVALID_CREDENTIALS",
                "E-mail ou senha inválidos."
        );
    }
}
