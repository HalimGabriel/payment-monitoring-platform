package com.gabrielhalim.paymonitor.payment.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.gabrielhalim.paymonitor.payment.exception.InvalidStatusTransitionException;

class PaymentTransactionTest {

    private static final Instant T0 = Instant.parse("2026-11-25T10:00:00Z");

    private PaymentTransaction newPayment() {
        return PaymentTransaction.register(
                new BigDecimal("150.00"), "BRL", PaymentMethod.PIX, "PAYFAST", "key-1", T0);
    }

    @Test
    void newPaymentStartsPendingWithoutCompletionData() {
        PaymentTransaction payment = newPayment();

        assertThat(payment.getId()).isNotNull();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getCreatedAt()).isEqualTo(T0);
        assertThat(payment.getCompletedAt()).isNull();
        assertThat(payment.getProcessingTimeMs()).isNull();
    }

    @Test
    void approvedPaymentRecordsCompletionAndProcessingTime() {
        PaymentTransaction payment = newPayment();

        payment.transitionTo(PaymentStatus.PROCESSING, T0.plusMillis(100), null, null);
        assertThat(payment.getCompletedAt()).isNull();

        payment.transitionTo(PaymentStatus.APPROVED, T0.plusMillis(820), null, null);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(payment.getCompletedAt()).isEqualTo(T0.plusMillis(820));
        assertThat(payment.getProcessingTimeMs()).isEqualTo(820);
    }

    @Test
    void failedPaymentStoresErrorDetails() {
        PaymentTransaction payment = newPayment();
        payment.transitionTo(PaymentStatus.PROCESSING, T0.plusMillis(50), null, null);

        payment.transitionTo(PaymentStatus.FAILED, T0.plusMillis(2100), "PROVIDER_ERROR", "Upstream returned 502");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getErrorCode()).isEqualTo("PROVIDER_ERROR");
        assertThat(payment.getErrorMessage()).isEqualTo("Upstream returned 502");
        assertThat(payment.getProcessingTimeMs()).isEqualTo(2100);
    }

    @Test
    void cannotSkipProcessing() {
        PaymentTransaction payment = newPayment();

        assertThatThrownBy(() -> payment.transitionTo(PaymentStatus.APPROVED, T0.plusSeconds(1), null, null))
                .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    void terminalPaymentRejectsFurtherTransitionsAndKeepsItsState() {
        PaymentTransaction payment = newPayment();
        payment.transitionTo(PaymentStatus.PROCESSING, T0.plusMillis(10), null, null);
        payment.transitionTo(PaymentStatus.APPROVED, T0.plusMillis(500), null, null);

        assertThatThrownBy(() -> payment.transitionTo(PaymentStatus.FAILED, T0.plusSeconds(5), "X", "late failure"))
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("APPROVED")
                .hasMessageContaining("FAILED");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(payment.getErrorCode()).isNull();
        assertThat(payment.getUpdatedAt()).isEqualTo(T0.plusMillis(500));
    }
}