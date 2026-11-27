package com.gabrielhalim.paymonitor.detection.rule;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.gabrielhalim.paymonitor.detection.DetectionRule;
import com.gabrielhalim.paymonitor.detection.Finding;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.RecentOutcome;
import com.gabrielhalim.paymonitor.detection.config.ConsecutiveFailuresProperties;
import com.gabrielhalim.paymonitor.incident.entity.Severity;
import com.gabrielhalim.paymonitor.payment.config.ProviderProperties;

/**
 * The last N final payments of a provider, all within the lookback, ended in failure or timeout.
 * It catches a provider that went down at low volume, which never reaches the minimum sample
 * of the failure-rate rule. Ten failures in a row leave no doubt, whatever the volume.
 */
@Component
public class ConsecutiveFailuresRule implements DetectionRule {

    public static final String CODE = "CONSECUTIVE_FAILURES";

    private final PaymentWindowReader reader;
    private final ProviderProperties providers;
    private final ConsecutiveFailuresProperties config;

    public ConsecutiveFailuresRule(PaymentWindowReader reader, ProviderProperties providers,
                                   ConsecutiveFailuresProperties config) {
        this.reader = reader;
        this.providers = providers;
        this.config = config;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<Finding> evaluate(Instant now) {
        Instant since = now.minus(config.lookback());
        List<Finding> findings = new ArrayList<>();

        for (String provider : providers.allowed()) {
            List<RecentOutcome> latest = reader.latestOutcomes(provider, config.count(), since);
            if (latest.size() < config.count() || !latest.stream().allMatch(RecentOutcome::bad)) {
                continue;
            }

            Instant oldest = latest.get(latest.size() - 1).completedAt();
            findings.add(new Finding(
                    CODE, provider, Severity.CRITICAL,
                    "Provider %s appears down (%d consecutive failures)".formatted(provider, config.count()),
                    "The last %d final payments of %s all ended in failure or timeout, the oldest at %s".formatted(
                            config.count(), provider, oldest),
                    latest.stream().map(RecentOutcome::paymentId).toList()));
        }
        return findings;
    }
}