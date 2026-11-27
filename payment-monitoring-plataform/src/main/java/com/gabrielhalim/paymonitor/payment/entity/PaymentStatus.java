package com.gabrielhalim.paymonitor.payment.entity;

import java.util.EnumSet;
import java.util.Set;
import java.util.Collections;

/**
 * Lifecycle of a payment. The transition rules live here so that no other
 * class needs to know them.
 *
 * PENDING -> PROCESSING | CANCELLED
 * PROCESSING -> APPROVED | FAILED | TIMEOUT | CANCELLED
 * APPROVED, FAILED, TIMEOUT, CANCELLED are terminal.
 */
public enum PaymentStatus {
    PENDING,
    PROCESSING,
    APPROVED,
    FAILED,
    TIMEOUT,
    CANCELLED;

    /**
     * Statuses in which the provider actually answered (or failed to answer).
     * Success and failure rates are computed over these only: PENDING/PROCESSING
     * have not had the chance to fail yet, and CANCELLED is not a provider outcome.
     */
    public static final Set<PaymentStatus> PROVIDER_OUTCOMES =
            Collections.unmodifiableSet(EnumSet.of(APPROVED, FAILED, TIMEOUT));

    public Set<PaymentStatus> allowedTransitions() {
        return switch (this) {
            case PENDING -> EnumSet.of(PROCESSING, CANCELLED);
            case PROCESSING -> EnumSet.of(APPROVED, FAILED, TIMEOUT, CANCELLED);
            case APPROVED, FAILED, TIMEOUT, CANCELLED -> EnumSet.noneOf(PaymentStatus.class);
        };
    }

    public boolean canTransitionTo(PaymentStatus target) {
        return allowedTransitions().contains(target);
    }

    public boolean isTerminal() {
        return allowedTransitions().isEmpty();
    }
}