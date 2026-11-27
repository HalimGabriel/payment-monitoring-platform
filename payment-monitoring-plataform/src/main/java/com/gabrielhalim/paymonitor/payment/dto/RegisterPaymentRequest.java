package com.gabrielhalim.paymonitor.payment.dto;

import java.math.BigDecimal;

import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Body of POST /api/v1/payments. The idempotency key travels in a header, not here. */
public record RegisterPaymentRequest(

        @NotNull
        @Positive
        @Digits(integer = 15, fraction = 4)
        BigDecimal amount,

        @NotBlank
        @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter upper case ISO 4217 code")
        String currency,

        @NotNull
        PaymentMethod paymentMethod,

        @NotBlank
        @Size(max = 50)
        String provider) {
}