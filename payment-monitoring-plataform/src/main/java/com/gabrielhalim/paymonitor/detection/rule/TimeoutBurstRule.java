package com.gabrielhalim.paymonitor.detection.rule;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.gabrielhalim.paymonitor.detection.DetectionRule;
import com.gabrielhalim.paymonitor.detection.Finding;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.ProviderOutcomes;
import com.gabrielhalim.paymonitor.detection.config.TimeoutBurstProperties;
import com.gabrielhalim.paymonitor.incident.entity.Severity;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

/** Several payments of the same provider timed out within the window. Based on a count, not a rate. */
@Component
public class TimeoutBurstRule implements DetectionRule {

    public static final String CODE = "TIMEOUT_BURST";

    private final PaymentWindowReader reader;
    private final TimeoutBurstProperties config;

    public TimeoutBurstRule(PaymentWindowReader reader, TimeoutBurstProperties config) {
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

        for (ProviderOutcomes outcomes : reader.outcomesByProvider(from, now)) {
            Optional<Severity> severity = severityFor(outcomes.timedOut());
            if (severity.isEmpty()) {
                continue;
            }

            String provider = outcomes.provider();
            findings.add(new Finding(
                    CODE, provider, severity.get(),
                    "Timeout burst on %s (%d in %s)".formatted(
                            provider, outcomes.timedOut(), Windows.describe(config.window())),
                    "%d payments of %s timed out in the last %s".formatted(
                            outcomes.timedOut(), provider, Windows.describe(config.window())),
                    reader.paymentIds(provider, EnumSet.of(PaymentStatus.TIMEOUT), from, now,
                            Finding.MAX_RELATED_PAYMENTS)));
        }
        return findings;
    }

    private Optional<Severity> severityFor(long timeouts) {
        if (timeouts >= config.highCount()) {
            return Optional.of(Severity.HIGH);
        }
        if (timeouts >= config.mediumCount()) {
            return Optional.of(Severity.MEDIUM);
        }
        return Optional.empty();
    }
}