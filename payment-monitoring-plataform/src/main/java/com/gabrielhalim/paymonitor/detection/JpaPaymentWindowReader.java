package com.gabrielhalim.paymonitor.detection;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * PostgreSQL implementation. The aggregates use native SQL (FILTER and percentile_cont are PostgreSQL features
 * that read better in SQL); the entity-shaped queries use HQL.
 */
@Repository
@Transactional(readOnly = true)
public class JpaPaymentWindowReader implements PaymentWindowReader {

    private static final String OUTCOMES_SQL = """
            SELECT provider,
                   COUNT(*) FILTER (WHERE status = 'APPROVED') AS approved,
                   COUNT(*) FILTER (WHERE status = 'FAILED')   AS failed,
                   COUNT(*) FILTER (WHERE status = 'TIMEOUT')  AS timed_out
              FROM payment_transaction
             WHERE completed_at >= :windowStart AND completed_at < :windowEnd
               AND status IN ('APPROVED', 'FAILED', 'TIMEOUT')
             GROUP BY provider
             ORDER BY provider
            """;

    private static final String LATENCY_SQL = """
            SELECT provider,
                   COUNT(*) AS samples,
                   percentile_cont(0.95) WITHIN GROUP (ORDER BY processing_time_ms) AS p95_ms
              FROM payment_transaction
             WHERE status = 'APPROVED' AND processing_time_ms IS NOT NULL
               AND completed_at >= :windowStart AND completed_at < :windowEnd
             GROUP BY provider
             ORDER BY provider
            """;

    @PersistenceContext
    private EntityManager em;

    @Override
    @SuppressWarnings("unchecked")
    public List<ProviderOutcomes> outcomesByProvider(Instant from, Instant to) {
        List<Object[]> rows = em.createNativeQuery(OUTCOMES_SQL)
                .setParameter("windowStart", from)
                .setParameter("windowEnd", to)
                .getResultList();
        return rows.stream()
                .map(r -> new ProviderOutcomes((String) r[0], number(r[1]), number(r[2]), number(r[3])))
                .toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<ProviderLatency> approvedLatencyByProvider(Instant from, Instant to) {
        List<Object[]> rows = em.createNativeQuery(LATENCY_SQL)
                .setParameter("windowStart", from)
                .setParameter("windowEnd", to)
                .getResultList();
        return rows.stream()
                .map(r -> new ProviderLatency((String) r[0], number(r[1]), ((Number) r[2]).doubleValue()))
                .toList();
    }

    @Override
    public List<RecentOutcome> latestOutcomes(String provider, int limit, Instant since) {
        requirePositive(limit);
        return em.createQuery("""
                select p.id, p.status, p.completedAt
                  from PaymentTransaction p
                 where p.provider = :provider and p.status in :statuses and p.completedAt >= :since
                 order by p.completedAt desc, p.id
                """, Object[].class)
                .setParameter("provider", provider)
                .setParameter("statuses", PaymentStatus.PROVIDER_OUTCOMES)
                .setParameter("since", since)
                .setMaxResults(limit)
                .getResultList().stream()
                .map(r -> new RecentOutcome((UUID) r[0], (PaymentStatus) r[1], (Instant) r[2]))
                .toList();
    }

    @Override
    public List<UUID> paymentIds(String provider, Set<PaymentStatus> statuses, Instant from, Instant to, int limit) {
        requirePositive(limit);
        return em.createQuery("""
                select p.id
                  from PaymentTransaction p
                 where p.provider = :provider and p.status in :statuses
                   and p.completedAt >= :windowStart and p.completedAt < :windowEnd
                 order by p.completedAt desc, p.id
                """, UUID.class)
                .setParameter("provider", provider)
                .setParameter("statuses", statuses)
                .setParameter("windowStart", from)
                .setParameter("windowEnd", to)
                .setMaxResults(limit)
                .getResultList();
    }

    private static long number(Object value) {
        return ((Number) value).longValue();
    }

    private static void requirePositive(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be at least 1");
        }
    }
}