package com.gabrielhalim.paymonitor.detection;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.gabrielhalim.paymonitor.incident.entity.Severity;

/**
 * What a detection rule found: a provider showing abnormal behavior.
 * The dedup key identifies "the same problem" across runs, so a provider that stays broken
 * is one incident and not one per run.
 */
public record Finding(String ruleCode, String provider, Severity severity, String title, String description,
                      List<UUID> relatedPaymentIds) {

    /** Cap on related payments stored per finding, so a large outage does not create a huge incident. */
    public static final int MAX_RELATED_PAYMENTS = 50;

    public Finding {
        Objects.requireNonNull(ruleCode, "ruleCode");
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(description, "description");
        relatedPaymentIds = List.copyOf(relatedPaymentIds);
    }

    public String dedupKey() {
        return ruleCode + ":" + provider;
    }
}