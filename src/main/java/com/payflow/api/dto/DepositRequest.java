package com.payflow.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record DepositRequest(
        @Schema(description = "Valor do depósito (estritamente maior que zero, até 2 casas decimais)", example = "250.00")
        @NotNull(message = "O valor do depósito é obrigatório.")
        @DecimalMin(value = "0.01", inclusive = true, message = "O valor do depósito deve ser maior que zero.")
        @Digits(integer = 17, fraction = 2, message = "O valor do depósito deve respeitar precisão de até 2 casas decimais.")
        BigDecimal amount
) {
}
