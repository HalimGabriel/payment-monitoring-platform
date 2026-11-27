package com.gabrielhalim.paymonitor.payment.dto;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Body of PATCH /api/v1/payments/{id}/status. Error fields only matter for FAILED and TIMEOUT. */
public record UpdatePaymentStatusRequest(

        @NotNull
        PaymentStatus status,

        @Size(max = 50)
        String errorCode,

        @Size(max = 500)
        String errorMessage) {
}