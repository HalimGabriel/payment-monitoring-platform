package com.gabrielhalim.paymonitor.payment.repository;

import java.util.EnumMap;
import java.util.Map;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/**
 * Aggregate queries over payments. Built with the Criteria API so that optional filters
 * (the same Specifications used by the listing) add conditions only when present.
 */
@Repository
public class PaymentStatsRepository {

    @PersistenceContext
    private EntityManager em;

    /** Number of payments per status. Statuses with no payments are absent from the map. */
    public Map<PaymentStatus, Long> countByStatus(Specification<PaymentTransaction> filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<PaymentTransaction> root = query.from(PaymentTransaction.class);

        query.multiselect(root.get("status").alias("status"), cb.count(root).alias("total"));
        Predicate predicate = filter.toPredicate(root, query, cb);
        if (predicate != null) {
            query.where(predicate);
        }
        query.groupBy(root.get("status"));

        Map<PaymentStatus, Long> counts = new EnumMap<>(PaymentStatus.class);
        for (Tuple row : em.createQuery(query).getResultList()) {
            counts.put(row.get("status", PaymentStatus.class), row.get("total", Long.class));
        }
        return counts;
    }

    /**
     * Average end-to-end processing time in milliseconds, over payments whose provider answered
     * (APPROVED, FAILED, TIMEOUT). Returns null when there is nothing to average.
     */
    public Double averageProcessingTimeMs(Specification<PaymentTransaction> filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Double> query = cb.createQuery(Double.class);
        Root<PaymentTransaction> root = query.from(PaymentTransaction.class);

        query.select(cb.avg(root.<Integer>get("processingTimeMs")));
        Predicate outcomes = root.get("status").in(PaymentStatus.PROVIDER_OUTCOMES);
        Predicate predicate = filter.toPredicate(root, query, cb);
        query.where(predicate == null ? outcomes : cb.and(predicate, outcomes));

        return em.createQuery(query).getSingleResult();
    }
}