package com.gabrielhalim.paymonitor.detection.rule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.gabrielhalim.paymonitor.detection.FakePaymentWindowReader;
import com.gabrielhalim.paymonitor.detection.Finding;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.ProviderOutcomes;
import com.gabrielhalim.paymonitor.detection.config.TimeoutBurstProperties;
import com.gabrielhalim.paymonitor.incident.entity.Severity;

class TimeoutBurstRuleTest {

    private static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");

    private final FakePaymentWindowReader reader = new FakePaymentWindowReader();
    private final TimeoutBurstRule rule =
            new TimeoutBurstRule(reader, new TimeoutBurstProperties(Duration.ofMinutes(5), 5, 15));

    private List<Finding> evaluate(ProviderOutcomes... outcomes) {
        reader.outcomes = List.of(outcomes);
        return rule.evaluate(NOW);
    }

    @Test
    void ignoresFewerTimeoutsThanTheThreshold() {
        assertThat(evaluate(new ProviderOutcomes("PAYFAST", 50, 0, 4))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({ "5,MEDIUM", "14,MEDIUM", "15,HIGH", "40,HIGH" })
    void severityGrowsWithTheNumberOfTimeouts(long timeouts, Severity expected) {
        List<Finding> findings = evaluate(new ProviderOutcomes("PAYFAST", 100, 0, timeouts));

        assertThat(findings).singleElement().satisfies(f -> assertThat(f.severity()).isEqualTo(expected));
    }

    @Test
    void plainFailuresAreNotTimeouts() {
        assertThat(evaluate(new ProviderOutcomes("PAYFAST", 0, 30, 0))).isEmpty();
    }

    @Test
    void findingNamesTheProviderAndTheCount() {
        Finding finding = evaluate(new ProviderOutcomes("PAYSAFE", 20, 0, 7)).get(0);

        assertThat(finding.title()).isEqualTo("Timeout burst on PAYSAFE (7 in 5 minutes)");
        assertThat(finding.dedupKey()).isEqualTo("TIMEOUT_BURST:PAYSAFE");
    }
}