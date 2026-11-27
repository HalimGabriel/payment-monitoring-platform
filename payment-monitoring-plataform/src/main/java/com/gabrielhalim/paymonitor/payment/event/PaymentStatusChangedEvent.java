package com.gabrielhalim.paymonitor.payment.event;

import java.util.UUID;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

/**
 * A payment moved to a new status. Published inside the update transaction;
 * processingTimeMs is only filled when the new status is terminal.
 */
public record PaymentStatusChangedEvent(UUID paymentId, String provider, PaymentStatus from, PaymentStatus to,
                                        Integer processingTimeMs) {
}