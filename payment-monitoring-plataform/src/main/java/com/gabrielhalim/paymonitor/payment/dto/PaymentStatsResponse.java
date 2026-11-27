package com.gabrielhalim.paymonitor.payment.dto;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

/**
 * Aggregates for a time window. Rates are fractions between 0 and 1 (0.2 = 20%) computed over
 * "finalized" payments only: APPROVED + FAILED + TIMEOUT.
 */
public record PaymentStatsResponse(
        Instant from,
        Instant to,
        String provider,
        long total,
        Map<PaymentStatus, Long> byStatus,
        long finalized,
        double successRate,
        double failureRate,
        Double averageProcessingTimeMs) {

    public static PaymentStatsResponse of(Instant from, Instant to, String provider,
                                          Map<PaymentStatus, Long> counts, Double averageProcessingTimeMs) {

        Map<PaymentStatus, Long> byStatus = new EnumMap<>(PaymentStatus.class);
        for (PaymentStatus status : PaymentStatus.values()) {
            byStatus.put(status, counts.getOrDefault(status, 0L));
        }

        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        long approved = byStatus.get(PaymentStatus.APPROVED);
        long failed = byStatus.get(PaymentStatus.FAILED) + byStatus.get(PaymentStatus.TIMEOUT);
        long finalized = approved + failed;

        double successRate = finalized == 0 ? 0.0 : round(approved / (double) finalized, 4);
        double failureRate = finalized == 0 ? 0.0 : round(failed / (double) finalized, 4);
        Double average = averageProcessingTimeMs == null ? null : round(averageProcessingTimeMs, 2);

        return new PaymentStatsResponse(from, to, provider, total, byStatus, finalized,
                successRate, failureRate, average);
    }

    private static double round(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }
}