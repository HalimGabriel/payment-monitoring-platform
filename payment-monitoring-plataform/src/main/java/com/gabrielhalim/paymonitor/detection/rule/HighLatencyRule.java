package com.gabrielhalim.paymonitor.detection.rule;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.gabrielhalim.paymonitor.detection.DetectionRule;
import com.gabrielhalim.paymonitor.detection.Finding;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.ProviderLatency;
import com.gabrielhalim.paymonitor.detection.config.HighLatencyProperties;
import com.gabrielhalim.paymonitor.incident.entity.Severity;

/**
 * The p95 processing time of a provider's approved payments is at or above the threshold.
 * p95 (not the average) because the average hides the slow tail that customers actually feel.
 */
@Component
public class HighLatencyRule implements DetectionRule {

    public static final String CODE = "HIGH_LATENCY";

    private final PaymentWindowReader reader;
    private final HighLatencyProperties config;

    public HighLatencyRule(PaymentWindowReader reader, HighLatencyProperties config) {
        this.reader = reader;
        this.config = config;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<Finding> evaluate(Instant now) {
        Instant from = now.minus(config.window());
        List<Finding> findings = new ArrayList<>();

        for (ProviderLatency latency : reader.approvedLatencyByProvider(from, now)) {
            if (latency.samples() < config.minSample()) {
                continue;
            }
            Optional<Severity> severity = severityFor(latency.p95Ms());
            if (severity.isEmpty()) {
                continue;
            }

            long threshold = severity.get() == Severity.HIGH ? config.highMs() : config.mediumMs();
            findings.add(new Finding(
                    CODE, latency.provider(), severity.get(),
                    "High latency on %s (p95 %d ms)".formatted(latency.provider(), Math.round(latency.p95Ms())),
                    "p95 processing time of %d approved payments was %d ms in the last %s (threshold %d ms)".formatted(
                            latency.samples(), Math.round(latency.p95Ms()),
                            Windows.describe(config.window()), threshold),
                    List.of()));
        }
        return findings;
    }

    private Optional<Severity> severityFor(double p95Ms) {
        if (p95Ms >= config.highMs()) {
            return Optional.of(Severity.HIGH);
        }
        if (p95Ms >= config.mediumMs()) {
            return Optional.of(Severity.MEDIUM);
        }
        return Optional.empty();
    }
}