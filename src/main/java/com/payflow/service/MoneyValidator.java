package com.payflow.service;

import com.payflow.domain.exception.InvalidRequestException;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class MoneyValidator {

    private MoneyValidator() {
    }

    public static BigDecimal requirePositiveAmount(BigDecimal value, String fieldName) {
        if (value == null) {
            throw new InvalidRequestException("INVALID_AMOUNT", "O campo '" + fieldName + "' é obrigatório.");
        }
        if (value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidRequestException("INVALID_AMOUNT", "O valor de '" + fieldName + "' deve ser maior que zero.");
        }
        return normalizeScale(value, fieldName);
    }

    public static BigDecimal requireNonNegativeAmount(BigDecimal value, String fieldName) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        }
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidRequestException("INVALID_AMOUNT", "O valor de '" + fieldName + "' não pode ser negativo.");
        }
        return normalizeScale(value, fieldName);
    }

    private static BigDecimal normalizeScale(BigDecimal value, String fieldName) {
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw new InvalidRequestException(
                    "INVALID_AMOUNT_SCALE",
                    "O valor de '" + fieldName + "' deve ter no máximo 2 casas decimais."
            );
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }
}
