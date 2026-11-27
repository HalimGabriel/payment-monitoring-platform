package com.gabrielhalim.paymonitor.payment.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;

import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

class RegisterPaymentRequestValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validator = Validation.byDefaultProvider()
                .configure()
                .messageInterpolator(new ParameterMessageInterpolator())
                .buildValidatorFactory()
                .getValidator();
    }

    private Set<String> invalidFields(RegisterPaymentRequest request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(Collectors.toSet());
    }

    private RegisterPaymentRequest valid() {
        return new RegisterPaymentRequest(new BigDecimal("150.00"), "BRL", PaymentMethod.PIX, "PAYFAST");
    }

    @Test
    void validRequestHasNoViolations() {
        assertThat(invalidFields(valid())).isEmpty();
    }

    @Test
    void rejectsZeroAndNegativeAmounts() {
        assertThat(invalidFields(new RegisterPaymentRequest(BigDecimal.ZERO, "BRL", PaymentMethod.PIX, "PAYFAST")))
                .containsExactly("amount");
        assertThat(invalidFields(new RegisterPaymentRequest(new BigDecimal("-5"), "BRL", PaymentMethod.PIX, "PAYFAST")))
                .containsExactly("amount");
    }

    @Test
    void rejectsMissingAmount() {
        assertThat(invalidFields(new RegisterPaymentRequest(null, "BRL", PaymentMethod.PIX, "PAYFAST")))
                .containsExactly("amount");
    }

    @Test
    void rejectsMoreThanFourDecimalPlaces() {
        assertThat(invalidFields(new RegisterPaymentRequest(new BigDecimal("1.12345"), "BRL", PaymentMethod.PIX, "PAYFAST")))
                .containsExactly("amount");
    }

    @Test
    void rejectsMalformedCurrency() {
        assertThat(invalidFields(new RegisterPaymentRequest(new BigDecimal("10"), "brl", PaymentMethod.PIX, "PAYFAST")))
                .containsExactly("currency");
        assertThat(invalidFields(new RegisterPaymentRequest(new BigDecimal("10"), "BRLX", PaymentMethod.PIX, "PAYFAST")))
                .containsExactly("currency");
    }

    @Test
    void rejectsMissingPaymentMethodAndBlankProvider() {
        assertThat(invalidFields(new RegisterPaymentRequest(new BigDecimal("10"), "BRL", null, "  ")))
                .containsExactlyInAnyOrder("paymentMethod", "provider");
    }
}