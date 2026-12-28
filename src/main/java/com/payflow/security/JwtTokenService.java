package com.payflow.security;

import com.payflow.config.PayFlowProperties;
import com.payflow.domain.entity.User;
import com.payflow.domain.exception.UnauthorizedException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
public class JwtTokenService {

    private final JwtEncoder jwtEncoder;
    private final PayFlowProperties properties;

    public JwtTokenService(JwtEncoder jwtEncoder, PayFlowProperties properties) {
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
    }

    public record IssuedToken(String token, long expiresInSeconds) {
    }

    public IssuedToken issueToken(User user) {
        Instant now = Instant.now();
        long expiresIn = properties.security().jwt().expirationSeconds();
        Instant expiresAt = now.plusSeconds(expiresIn);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.security().jwt().issuer())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("name", user.getFullName())
                .claim("accountType", user.getAccountType().name())
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String tokenValue = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(tokenValue, expiresIn);
    }

    public static UUID extractAuthenticatedUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new UnauthorizedException("UNAUTHORIZED", "Usuário autenticado não identificado no token JWT.");
        }
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException ex) {
            throw new UnauthorizedException("INVALID_TOKEN_SUBJECT", "Identificador de usuário inválido no token JWT.");
        }
    }
}
