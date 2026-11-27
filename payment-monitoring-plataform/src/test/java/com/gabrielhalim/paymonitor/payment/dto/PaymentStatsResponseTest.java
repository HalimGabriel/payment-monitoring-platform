package com.gabrielhalim.paymonitor.payment.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

class PaymentStatsResponseTest {

    private static final Instant FROM = Instant.parse("2026-11-25T09:00:00Z");
    private static final Instant TO = Instant.parse("2026-11-25T10:00:00Z");

    @Test
    void computesRatesOverProviderOutcomesOnly() {
        Map<PaymentStatus, Long> counts = Map.of(
                PaymentStatus.APPROVED, 24L,
                PaymentStatus.FAILED, 4L,
                PaymentStatus.TIMEOUT, 2L,
                PaymentStatus.PENDING, 10L,
                PaymentStatus.PROCESSING, 5L,
                PaymentStatus.CANCELLED, 3L);

        PaymentStatsResponse stats = PaymentStatsResponse.of(FROM, TO, "PAYFAST", counts, 820.0);

        assertThat(stats.total()).isEqualTo(48);
        assertThat(stats.finalized()).isEqualTo(30);
        assertThat(stats.failureRate()).isEqualTo(0.2);
        assertThat(stats.successRate()).isEqualTo(0.8);
        assertThat(stats.averageProcessingTimeMs()).isEqualTo(820.0);
    }

    @Test
    void emptyWindowYieldsZerosAndAllStatusesPresent() {
        PaymentStatsResponse stats = PaymentStatsResponse.of(FROM, TO, null, Map.of(), null);

        assertThat(stats.total()).isZero();
        assertThat(stats.finalized()).isZero();
        assertThat(stats.failureRate()).isZero();
        assertThat(stats.successRate()).isZero();
        assertThat(stats.averageProcessingTimeMs()).isNull();
        assertThat(stats.byStatus()).containsKeys(PaymentStatus.values());
        assertThat(stats.byStatus().values()).containsOnly(0L);
    }

    @Test
    void onlyUnresolvedPaymentsDoNotProduceAFailureRate() {
        Map<PaymentStatus, Long> counts = Map.of(PaymentStatus.PENDING, 7L, PaymentStatus.PROCESSING, 3L);

        PaymentStatsResponse stats = PaymentStatsResponse.of(FROM, TO, null, counts, null);

        assertThat(stats.total()).isEqualTo(10);
        assertThat(stats.failureRate()).isZero();
    }

    @Test
    void roundsRatesToFourDecimalsAndAverageToTwo() {
        Map<PaymentStatus, Long> counts = Map.of(PaymentStatus.APPROVED, 2L, PaymentStatus.FAILED, 1L);

        PaymentStatsResponse stats = PaymentStatsResponse.of(FROM, TO, null, counts, 1234.5678);

        assertThat(stats.failureRate()).isEqualTo(0.3333);
        assertThat(stats.successRate()).isEqualTo(0.6667);
        assertThat(stats.averageProcessingTimeMs()).isEqualTo(1234.57);
    }
}