package com.gabrielhalim.paymonitor.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;

/** What the API returns for a payment. Internal fields such as the optimistic-lock version stay hidden. */
public record PaymentResponse(
        UUID id,
        BigDecimal amount,
        String currency,
        PaymentMethod paymentMethod,
        String provider,
        PaymentStatus status,
        String errorCode,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant completedAt,
        Integer processingTimeMs) {

    public static PaymentResponse from(PaymentTransaction p) {
        return new PaymentResponse(
                p.getId(),
                p.getAmount(),
                p.getCurrency(),
                p.getPaymentMethod(),
                p.getProvider(),
                p.getStatus(),
                p.getErrorCode(),
                p.getErrorMessage(),
                p.getCreatedAt(),
                p.getUpdatedAt(),
                p.getCompletedAt(),
                p.getProcessingTimeMs());
    }
}