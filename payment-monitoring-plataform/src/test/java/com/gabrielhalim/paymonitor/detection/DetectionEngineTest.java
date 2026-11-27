package com.gabrielhalim.paymonitor.detection;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import com.gabrielhalim.paymonitor.incident.entity.Severity;

class DetectionEngineTest {

    private static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");

    private static DetectionRule rule(String code, Function<Instant, List<Finding>> behavior) {
        return new DetectionRule() {
            @Override
            public String code() {
                return code;
            }

            @Override
            public List<Finding> evaluate(Instant now) {
                return behavior.apply(now);
            }
        };
    }

    private static Finding finding(String code, String provider) {
        return new Finding(code, provider, Severity.MEDIUM, "title", "description", List.of());
    }

    @Test
    void collectsTheFindingsOfEveryRule() {
        DetectionEngine engine = new DetectionEngine(List.of(
                rule("A", now -> List.of(finding("A", "PAYFAST"))),
                rule("B", now -> List.of(finding("B", "PAYSAFE"), finding("B", "QUICKPAY")))));

        assertThat(engine.evaluate(NOW)).extracting(Finding::dedupKey)
                .containsExactly("A:PAYFAST", "B:PAYSAFE", "B:QUICKPAY");
    }

    @Test
    void aFailingRuleDoesNotStopTheOthers() {
        DetectionEngine engine = new DetectionEngine(List.of(
                rule("BROKEN", now -> {
                    throw new IllegalStateException("bug in the rule");
                }),
                rule("OK", now -> List.of(finding("OK", "PAYFAST")))));

        assertThat(engine.evaluate(NOW)).extracting(Finding::dedupKey).containsExactly("OK:PAYFAST");
    }

    @Test
    void passesTheSameInstantToEveryRule() {
        DetectionEngine engine = new DetectionEngine(List.of(
                rule("A", now -> List.of(finding("A", now.toString()))),
                rule("B", now -> List.of(finding("B", now.toString())))));

        assertThat(engine.evaluate(NOW)).extracting(Finding::provider)
                .containsOnly(NOW.toString());
    }
}