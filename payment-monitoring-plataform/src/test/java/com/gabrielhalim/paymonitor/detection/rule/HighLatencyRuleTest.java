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
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.ProviderLatency;
import com.gabrielhalim.paymonitor.detection.config.HighLatencyProperties;
import com.gabrielhalim.paymonitor.incident.entity.Severity;

class HighLatencyRuleTest {

    private static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");

    private final FakePaymentWindowReader reader = new FakePaymentWindowReader();
    private final HighLatencyRule rule =
            new HighLatencyRule(reader, new HighLatencyProperties(Duration.ofMinutes(5), 20, 3000, 6000));

    private List<Finding> evaluate(ProviderLatency... latencies) {
        reader.latencies = List.of(latencies);
        return rule.evaluate(NOW);
    }

    @Test
    void ignoresProvidersBelowTheMinimumSample() {
        assertThat(evaluate(new ProviderLatency("PAYSAFE", 5, 9000))).isEmpty();
    }

    @Test
    void ignoresLatencyBelowTheThreshold() {
        assertThat(evaluate(new ProviderLatency("PAYSAFE", 50, 2999.9))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({ "3000,MEDIUM", "5999.9,MEDIUM", "6000,HIGH", "15000,HIGH" })
    void severityGrowsWithTheLatency(double p95Ms, Severity expected) {
        List<Finding> findings = evaluate(new ProviderLatency("PAYSAFE", 50, p95Ms));

        assertThat(findings).singleElement().satisfies(f -> assertThat(f.severity()).isEqualTo(expected));
    }

    @Test
    void evaluatesEachProviderOnItsOwn() {
        List<Finding> findings = evaluate(
                new ProviderLatency("PAYFAST", 50, 400),
                new ProviderLatency("PAYSAFE", 50, 4200));

        assertThat(findings).singleElement().satisfies(f -> assertThat(f.provider()).isEqualTo("PAYSAFE"));
    }

    @Test
    void findingReportsTheMeasuredLatencyAndTheThresholdCrossed() {
        Finding finding = evaluate(new ProviderLatency("PAYSAFE", 35, 4200.4)).get(0);

        assertThat(finding.title()).isEqualTo("High latency on PAYSAFE (p95 4200 ms)");
        assertThat(finding.description()).contains("35 approved payments").contains("threshold 3000 ms");
        assertThat(finding.dedupKey()).isEqualTo("HIGH_LATENCY:PAYSAFE");
    }
}