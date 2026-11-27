package com.gabrielhalim.paymonitor.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class PaymentGaugesTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final PaymentTransactionRepository payments = mock(PaymentTransactionRepository.class);
    private final PaymentGauges gauges = new PaymentGauges(registry, payments);

    private double gauge(String status) {
        return registry.get("payments.in.flight").tag("status", status).gauge().value();
    }

    @Test
    void startsAtZero() {
        assertThat(gauge("PENDING")).isZero();
        assertThat(gauge("PROCESSING")).isZero();
    }

    @Test
    void refreshPublishesTheCurrentCounts() {
        when(payments.countByStatus(PaymentStatus.PENDING)).thenReturn(4L);
        when(payments.countByStatus(PaymentStatus.PROCESSING)).thenReturn(2L);

        gauges.refresh();

        assertThat(gauge("PENDING")).isEqualTo(4.0);
        assertThat(gauge("PROCESSING")).isEqualTo(2.0);
    }

    @Test
    void failedRefreshKeepsThePreviousValuesAndDoesNotThrow() {
        when(payments.countByStatus(PaymentStatus.PENDING)).thenReturn(7L);
        when(payments.countByStatus(PaymentStatus.PROCESSING)).thenReturn(1L);
        gauges.refresh();

        doThrow(new IllegalStateException("db down")).when(payments).countByStatus(any(PaymentStatus.class));
        gauges.refresh();

        assertThat(gauge("PENDING")).isEqualTo(7.0);
        assertThat(gauge("PROCESSING")).isEqualTo(1.0);
    }
}