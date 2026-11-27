package com.gabrielhalim.paymonitor.payment.service;

import com.gabrielhalim.paymonitor.payment.dto.PaymentResponse;

/** Outcome of a registration. created=false means an earlier identical request was replayed. */
public record RegistrationResult(PaymentResponse payment, boolean created) {
}