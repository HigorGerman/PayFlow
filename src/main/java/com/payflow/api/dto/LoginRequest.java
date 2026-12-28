package com.payflow.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @Schema(description = "E-mail cadastrado do usuário", example = "ana.silva@email.com")
        @NotBlank(message = "O e-mail é obrigatório.")
        @Email(message = "O e-mail informado é inválido.")
        String email,

        @Schema(description = "Senha da conta", example = "SenhaForte@123")
        @NotBlank(message = "A senha é obrigatória.")
        String password
) {
}
