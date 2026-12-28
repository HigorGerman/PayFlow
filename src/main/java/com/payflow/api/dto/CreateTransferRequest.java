package com.payflow.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record CreateTransferRequest(
        @Schema(description = "UUID opcional do remetente (validado contra o usuário autenticado no JWT)", example = "11111111-1111-1111-1111-111111111111")
        UUID payerId,

        @Schema(description = "UUID do usuário destinatário (opcional se payeeKey for informado)", example = "22222222-2222-2222-2222-222222222222")
        UUID payeeId,

        @Schema(description = "Chave do destinatário: e-mail ou CPF/CNPJ (opcional se payeeId for informado)", example = "loja@payflow.com")
        String payeeKey,

        @Schema(description = "Valor da transferência (> 0.00, até 2 casas decimais)", example = "100.50")
        @NotNull(message = "O valor da transferência (amount) é obrigatório.")
        @DecimalMin(value = "0.01", inclusive = true, message = "O valor da transferência deve ser maior que zero.")
        @Digits(integer = 17, fraction = 2, message = "O valor da transferência deve respeitar precisão de até 2 casas decimais.")
        BigDecimal amount
) {
}
