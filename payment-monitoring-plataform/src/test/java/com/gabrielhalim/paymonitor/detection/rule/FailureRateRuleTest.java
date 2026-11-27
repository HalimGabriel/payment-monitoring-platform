package com.gabrielhalim.paymonitor.detection.rule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.gabrielhalim.paymonitor.detection.FakePaymentWindowReader;
import com.gabrielhalim.paymonitor.detection.Finding;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.ProviderOutcomes;
import com.gabrielhalim.paymonitor.detection.config.FailureRateProperties;
import com.gabrielhalim.paymonitor.incident.entity.Severity;

class FailureRateRuleTest {

    private static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");
    private final Locale originalLocale = Locale.getDefault();

    private final FakePaymentWindowReader reader = new FakePaymentWindowReader();
    private final FailureRateRule rule = new FailureRateRule(reader,
            new FailureRateProperties(Duration.ofMinutes(5), 20, 0.10, 0.20, 0.40));

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    private List<Finding> evaluate(ProviderOutcomes... outcomes) {
        reader.outcomes = List.of(outcomes);
        return rule.evaluate(NOW);
    }

    @Test
    void readsTheConfiguredWindowEndingNow() {
        evaluate();

        assertThat(reader.windowStart).isEqualTo(NOW.minus(Duration.ofMinutes(5)));
        assertThat(reader.windowEnd).isEqualTo(NOW);
    }

    @Test
    void ignoresProvidersBelowTheMinimumSampleEvenAtOneHundredPercentFailure() {
        assertThat(evaluate(new ProviderOutcomes("PAYFAST", 0, 3, 0))).isEmpty();
    }

    @Test
    void ignoresRatesBelowTheThreshold() {
        assertThat(evaluate(new ProviderOutcomes("PAYFAST", 19, 1, 0))).isEmpty(); // 5%
    }

    @ParameterizedTest
    @CsvSource({
            "18,1,1,MEDIUM",   // 10% exactly: at the threshold counts
            "17,2,1,MEDIUM",   // 15%
            "16,3,1,HIGH",     // 20% exactly
            "14,5,1,HIGH",     // 30%
            "12,6,2,CRITICAL"  // 40% exactly
    })
    void severityGrowsWithTheRate(long approved, long failed, long timedOut, Severity expected) {
        List<Finding> findings = evaluate(new ProviderOutcomes("PAYFAST", approved, failed, timedOut));

        assertThat(findings).singleElement().satisfies(f -> assertThat(f.severity()).isEqualTo(expected));
    }

    @Test
    void evaluatesEachProviderOnItsOwn() {
        List<Finding> findings = evaluate(
                new ProviderOutcomes("PAYFAST", 12, 6, 2),
                new ProviderOutcomes("PAYSAFE", 40, 0, 0));

        assertThat(findings).singleElement().satisfies(f -> assertThat(f.provider()).isEqualTo("PAYFAST"));
    }

    @Test
    void findingDescribesTheProblemAndCarriesTheRelatedPayments() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        reader.relatedIds = List.of(first, second);

        Finding finding = evaluate(new ProviderOutcomes("PAYFAST", 24, 4, 2)).get(0);

        assertThat(finding.severity()).isEqualTo(Severity.HIGH);
        assertThat(finding.title()).isEqualTo("High failure rate on PAYFAST (20.0%)");
        assertThat(finding.description()).contains("6 of 30").contains("4 failed, 2 timed out").contains("5 minutes");
        assertThat(finding.dedupKey()).isEqualTo("FAILURE_RATE:PAYFAST");
        assertThat(finding.relatedPaymentIds()).containsExactly(first, second);
    }

    @Test
    void numbersAreFormattedIndependentlyOfTheServerLocale() {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));

        Finding finding = evaluate(new ProviderOutcomes("PAYFAST", 24, 4, 2)).get(0);

        assertThat(finding.title()).contains("20.0%").doesNotContain("20,0");
    }
}