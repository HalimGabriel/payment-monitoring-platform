package com.gabrielhalim.paymonitor.detection.rule;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.gabrielhalim.paymonitor.detection.DetectionRule;
import com.gabrielhalim.paymonitor.detection.Finding;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.ProviderOutcomes;
import com.gabrielhalim.paymonitor.detection.config.FailureRateProperties;
import com.gabrielhalim.paymonitor.incident.entity.Severity;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

/**
 * A provider's failure rate in the window is at or above the threshold. Providers with fewer final
 * outcomes than the minimum sample are ignored: 1 failure out of 3 payments is noise, not an outage.
 */
@Component
public class FailureRateRule implements DetectionRule {

    public static final String CODE = "FAILURE_RATE";

    private static final Set<PaymentStatus> BAD = EnumSet.of(PaymentStatus.FAILED, PaymentStatus.TIMEOUT);

    private final PaymentWindowReader reader;
    private final FailureRateProperties config;

    public FailureRateRule(PaymentWindowReader reader, FailureRateProperties config) {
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
            if (outcomes.finalized() < config.minSample()) {
                continue;
            }
            double rate = outcomes.failureRate();
            Optional<Severity> severity = severityFor(rate);
            if (severity.isEmpty()) {
                continue;
            }

            String provider = outcomes.provider();
            findings.add(new Finding(
                    CODE, provider, severity.get(),
                    "High failure rate on %s (%s)".formatted(provider, Windows.percent(rate)),
                    "%d of %d final payments failed or timed out in the last %s (%d failed, %d timed out)".formatted(
                            outcomes.bad(), outcomes.finalized(), Windows.describe(config.window()),
                            outcomes.failed(), outcomes.timedOut()),
                    reader.paymentIds(provider, BAD, from, now, Finding.MAX_RELATED_PAYMENTS)));
        }
        return findings;
    }

    private Optional<Severity> severityFor(double rate) {
        if (rate >= config.criticalThreshold()) {
            return Optional.of(Severity.CRITICAL);
        }
        if (rate >= config.highThreshold()) {
            return Optional.of(Severity.HIGH);
        }
        if (rate >= config.mediumThreshold()) {
            return Optional.of(Severity.MEDIUM);
        }
        return Optional.empty();
    }
}