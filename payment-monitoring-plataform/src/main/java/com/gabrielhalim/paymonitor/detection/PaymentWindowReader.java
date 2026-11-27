package com.gabrielhalim.paymonitor.detection;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

/**
 * What the detection rules need to know about payments. A port: the rules depend on this interface,
 * so they can be tested without a database. All windows are [from, to): from inclusive, to exclusive,
 * measured by the moment the payment reached its final status (completed_at).
 */
public interface PaymentWindowReader {

    /** Outcomes per provider in the window. Providers without outcomes are absent. */
    List<ProviderOutcomes> outcomesByProvider(Instant from, Instant to);

    /** 95th percentile of the processing time of APPROVED payments, per provider. */
    List<ProviderLatency> approvedLatencyByProvider(Instant from, Instant to);

    /** Latest final outcomes (APPROVED, FAILED, TIMEOUT) of a provider, newest first, completed at or after "since". */
    List<RecentOutcome> latestOutcomes(String provider, int limit, Instant since);

    /** Ids of the provider's payments that ended in one of the statuses inside the window, newest first. */
    List<UUID> paymentIds(String provider, Set<PaymentStatus> statuses, Instant from, Instant to, int limit);

    /**
     * Same definition used by the statistics API and the Grafana dashboard:
     * the failure rate is computed over final provider outcomes only.
     */
    record ProviderOutcomes(String provider, long approved, long failed, long timedOut) {

        public long finalized() {
            return approved + failed + timedOut;
        }

        public long bad() {
            return failed + timedOut;
        }

        public double failureRate() {
            return finalized() == 0 ? 0.0 : (double) bad() / finalized();
        }
    }

    record ProviderLatency(String provider, long samples, double p95Ms) {
    }

    record RecentOutcome(UUID paymentId, PaymentStatus status, Instant completedAt) {

        public boolean bad() {
            return status == PaymentStatus.FAILED || status == PaymentStatus.TIMEOUT;
        }
    }
}