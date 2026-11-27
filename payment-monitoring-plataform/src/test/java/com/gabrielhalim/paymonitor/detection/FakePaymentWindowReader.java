package com.gabrielhalim.paymonitor.detection;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

/** Hand-written fake: the rules are tested as pure logic, without a database. It also records the windows asked. */
public class FakePaymentWindowReader implements PaymentWindowReader {

    public List<ProviderOutcomes> outcomes = List.of();
    public List<ProviderLatency> latencies = List.of();
    public Map<String, List<RecentOutcome>> latest = Map.of();
    public List<UUID> relatedIds = List.of();

    public Instant windowStart;
    public Instant windowEnd;
    public Instant latestSince;

    @Override
    public List<ProviderOutcomes> outcomesByProvider(Instant from, Instant to) {
        windowStart = from;
        windowEnd = to;
        return outcomes;
    }

    @Override
    public List<ProviderLatency> approvedLatencyByProvider(Instant from, Instant to) {
        windowStart = from;
        windowEnd = to;
        return latencies;
    }

    @Override
    public List<RecentOutcome> latestOutcomes(String provider, int limit, Instant since) {
        latestSince = since;
        return latest.getOrDefault(provider, List.of()).stream().limit(limit).toList();
    }

    @Override
    public List<UUID> paymentIds(String provider, Set<PaymentStatus> statuses, Instant from, Instant to, int limit) {
        return relatedIds;
    }
}