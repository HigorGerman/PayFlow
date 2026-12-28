package com.payflow.api.dto;

import com.payflow.domain.enums.AccountType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateUserRequest(
        @Schema(description = "Nome completo do usuário ou razão social", example = "Ana Beatriz Silva")
        @NotBlank(message = "O nome completo é obrigatório.")
        @Size(max = 150, message = "O nome completo deve ter no máximo 150 caracteres.")
        String fullName,

        @Schema(description = "CPF (11 dígitos) ou CNPJ (14 dígitos), com ou sem formatação", example = "12345678901")
        @NotBlank(message = "O CPF ou CNPJ é obrigatório.")
        @Size(max = 20, message = "O documento deve ter no máximo 20 caracteres.")
        String document,

        @Schema(description = "Endereço de e-mail único", example = "ana.silva@email.com")
        @NotBlank(message = "O e-mail é obrigatório.")
        @Email(message = "O e-mail informado é inválido.")
        @Size(max = 180, message = "O e-mail deve ter no máximo 180 caracteres.")
        String email,

        @Schema(description = "Senha de acesso (armazenada com hash BCrypt)", example = "SenhaForte@123")
        @NotBlank(message = "A senha é obrigatória.")
        @Size(min = 6, max = 72, message = "A senha deve ter entre 6 e 72 caracteres.")
        String password,

        @Schema(description = "Tipo da conta (COMMON ou MERCHANT)", example = "COMMON")
        @NotNull(message = "O tipo de conta é obrigatório.")
        AccountType accountType,

        @Schema(description = "Saldo inicial opcional (apenas em ambiente de desenvolvimento/testes)", example = "0.00")
        @PositiveOrZero(message = "O saldo inicial não pode ser negativo.")
        @Digits(integer = 17, fraction = 2, message = "O saldo inicial deve ter no máximo 2 casas decimais.")
        BigDecimal initialBalance
) {
}
