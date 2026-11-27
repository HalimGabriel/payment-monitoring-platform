package com.gabrielhalim.paymonitor.payment.exception;

import java.util.UUID;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

/** Thrown when a payment is asked to move to a status its current state does not allow. */
public class InvalidStatusTransitionException extends RuntimeException {

    public InvalidStatusTransitionException(UUID paymentId, PaymentStatus from, PaymentStatus to) {
        super("Payment %s cannot transition from %s to %s".formatted(paymentId, from, to));
    }
}