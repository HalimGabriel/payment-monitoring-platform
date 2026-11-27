package com.gabrielhalim.paymonitor.monitoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.gabrielhalim.paymonitor.payment.config.ProviderProperties;
import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.event.PaymentRegisteredEvent;
import com.gabrielhalim.paymonitor.payment.event.PaymentStatusChangedEvent;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class PaymentMetricsTest {

    private SimpleMeterRegistry registry;
    private PaymentMetrics metrics;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new PaymentMetrics(registry, new ProviderProperties(List.of("PAYFAST", "PAYSAFE")));
    }

    private double count(String name, String... tags) {
        return registry.get(name).tags(tags).counter().count();
    }

    private Timer timer(String provider, String status) {
        return registry.get(PaymentMetrics.DURATION).tags("provider", provider, "status", status).timer();
    }

    private double totalCompleted() {
        return registry.find(PaymentMetrics.COMPLETED).counters().stream().mapToDouble(Counter::count).sum();
    }

    private PaymentStatusChangedEvent change(String provider, PaymentStatus from, PaymentStatus to, Integer ms) {
        return new PaymentStatusChangedEvent(UUID.randomUUID(), provider, from, to, ms);
    }

    @Test
    void everySeriesExistsAtZeroBeforeAnyTraffic() {
        assertThat(count(PaymentMetrics.REGISTERED, "provider", "PAYFAST", "method", "PIX")).isZero();
        assertThat(count(PaymentMetrics.COMPLETED, "provider", "PAYSAFE", "status", "TIMEOUT")).isZero();
        assertThat(timer("PAYFAST", "APPROVED").count()).isZero();
    }

    @Test
    void registrationIncrementsOnlyItsOwnSeries() {
        metrics.onRegistered(new PaymentRegisteredEvent(UUID.randomUUID(), "PAYFAST", PaymentMethod.PIX));

        assertThat(count(PaymentMetrics.REGISTERED, "provider", "PAYFAST", "method", "PIX")).isEqualTo(1.0);
        assertThat(count(PaymentMetrics.REGISTERED, "provider", "PAYFAST", "method", "CREDIT_CARD")).isZero();
        assertThat(count(PaymentMetrics.REGISTERED, "provider", "PAYSAFE", "method", "PIX")).isZero();
    }

    @Test
    void nonTerminalTransitionsAreNotCounted() {
        metrics.onStatusChanged(change("PAYFAST", PaymentStatus.PENDING, PaymentStatus.PROCESSING, null));

        assertThat(totalCompleted()).isZero();
    }

    @Test
    void approvedPaymentIsCountedAndItsLatencyRecorded() {
        metrics.onStatusChanged(change("PAYFAST", PaymentStatus.PROCESSING, PaymentStatus.APPROVED, 820));

        assertThat(count(PaymentMetrics.COMPLETED, "provider", "PAYFAST", "status", "APPROVED")).isEqualTo(1.0);
        assertThat(timer("PAYFAST", "APPROVED").count()).isEqualTo(1);
        assertThat(timer("PAYFAST", "APPROVED").totalTime(TimeUnit.MILLISECONDS)).isEqualTo(820.0);
    }

    @Test
    void timeoutsKeepTheirOwnStatusLabel() {
        metrics.onStatusChanged(change("PAYSAFE", PaymentStatus.PROCESSING, PaymentStatus.TIMEOUT, 15_000));

        assertThat(count(PaymentMetrics.COMPLETED, "provider", "PAYSAFE", "status", "TIMEOUT")).isEqualTo(1.0);
        assertThat(timer("PAYSAFE", "TIMEOUT").totalTime(TimeUnit.MILLISECONDS)).isEqualTo(15_000.0);
        assertThat(timer("PAYSAFE", "APPROVED").count()).isZero();
    }

    @Test
    void cancelledPaymentsAreCountedButNeverTimed() {
        metrics.onStatusChanged(change("PAYFAST", PaymentStatus.PENDING, PaymentStatus.CANCELLED, 40));

        assertThat(count(PaymentMetrics.COMPLETED, "provider", "PAYFAST", "status", "CANCELLED")).isEqualTo(1.0);
        long timedPayments = registry.find(PaymentMetrics.DURATION).timers().stream().mapToLong(Timer::count).sum();
        assertThat(timedPayments).isZero();
    }
}