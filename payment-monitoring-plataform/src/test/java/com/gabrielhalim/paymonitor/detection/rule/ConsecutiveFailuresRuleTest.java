package com.gabrielhalim.paymonitor.detection.rule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.gabrielhalim.paymonitor.detection.FakePaymentWindowReader;
import com.gabrielhalim.paymonitor.detection.Finding;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.RecentOutcome;
import com.gabrielhalim.paymonitor.detection.config.ConsecutiveFailuresProperties;
import com.gabrielhalim.paymonitor.incident.entity.Severity;
import com.gabrielhalim.paymonitor.payment.config.ProviderProperties;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

class ConsecutiveFailuresRuleTest {

    private static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");

    private final FakePaymentWindowReader reader = new FakePaymentWindowReader();
    private final ConsecutiveFailuresRule rule = new ConsecutiveFailuresRule(
            reader,
            new ProviderProperties(List.of("PAYFAST", "PAYSAFE")),
            new ConsecutiveFailuresProperties(3, Duration.ofMinutes(15)));

    /** Newest first, one payment every 10 seconds going back from NOW. */
    private static List<RecentOutcome> outcomes(PaymentStatus... statuses) {
        List<RecentOutcome> result = new ArrayList<>();
        for (int i = 0; i < statuses.length; i++) {
            result.add(new RecentOutcome(java.util.UUID.randomUUID(), statuses[i], NOW.minusSeconds(10L * (i + 1))));
        }
        return result;
    }

    @Test
    void opensACriticalFindingWhenTheLastNPaymentsAllFailed() {
        reader.latest = Map.of("PAYFAST", outcomes(PaymentStatus.FAILED, PaymentStatus.TIMEOUT, PaymentStatus.FAILED));

        List<Finding> findings = rule.evaluate(NOW);

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.provider()).isEqualTo("PAYFAST");
            assertThat(f.severity()).isEqualTo(Severity.CRITICAL);
            assertThat(f.title()).isEqualTo("Provider PAYFAST appears down (3 consecutive failures)");
            assertThat(f.relatedPaymentIds()).hasSize(3);
            assertThat(f.dedupKey()).isEqualTo("CONSECUTIVE_FAILURES:PAYFAST");
        });
    }

    @Test
    void oneSuccessAmongTheLastNBreaksTheStreak() {
        reader.latest = Map.of("PAYFAST", outcomes(PaymentStatus.FAILED, PaymentStatus.APPROVED, PaymentStatus.FAILED));

        assertThat(rule.evaluate(NOW)).isEmpty();
    }

    @Test
    void needsAtLeastNPaymentsInTheLookback() {
        reader.latest = Map.of("PAYFAST", outcomes(PaymentStatus.FAILED, PaymentStatus.FAILED));

        assertThat(rule.evaluate(NOW)).isEmpty();
    }

    @Test
    void asksOnlyForPaymentsInsideTheLookback() {
        rule.evaluate(NOW);

        assertThat(reader.latestSince).isEqualTo(NOW.minus(Duration.ofMinutes(15)));
    }

    @Test
    void checksEachConfiguredProviderIndependently() {
        reader.latest = Map.of(
                "PAYFAST", outcomes(PaymentStatus.APPROVED, PaymentStatus.FAILED, PaymentStatus.FAILED),
                "PAYSAFE", outcomes(PaymentStatus.TIMEOUT, PaymentStatus.TIMEOUT, PaymentStatus.TIMEOUT));

        List<Finding> findings = rule.evaluate(NOW);

        assertThat(findings).singleElement().satisfies(f -> assertThat(f.provider()).isEqualTo("PAYSAFE"));
    }
}