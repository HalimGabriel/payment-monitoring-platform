package com.gabrielhalim.paymonitor.payment.event;

import java.util.UUID;

import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;

/** A new payment was persisted. Published inside the registration transaction. */
public record PaymentRegisteredEvent(UUID paymentId, String provider, PaymentMethod method) {
}