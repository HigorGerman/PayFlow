package com.payflow.service;

import com.payflow.domain.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyValidatorTest {

    @Test
    void shouldNormalizeValidPositiveAmountsToTwoDecimalPlaces() {
        assertThat(MoneyValidator.requirePositiveAmount(new BigDecimal("10"), "amount"))
                .isEqualByComparingTo("10.00")
                .hasToString("10.00");
        assertThat(MoneyValidator.requirePositiveAmount(new BigDecimal("25.5"), "amount"))
                .hasToString("25.50");
        assertThat(MoneyValidator.requirePositiveAmount(new BigDecimal("99.990"), "amount"))
                .hasToString("99.99");
    }

    @Test
    void shouldRejectZeroNegativeNullOrExcessiveDecimalScale() {
        assertThatThrownBy(() -> MoneyValidator.requirePositiveAmount(null, "amount"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> MoneyValidator.requirePositiveAmount(BigDecimal.ZERO, "amount"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> MoneyValidator.requirePositiveAmount(new BigDecimal("-0.01"), "amount"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> MoneyValidator.requirePositiveAmount(new BigDecimal("10.129"), "amount"))
                .isInstanceOf(InvalidRequestException.class);
    }
}
