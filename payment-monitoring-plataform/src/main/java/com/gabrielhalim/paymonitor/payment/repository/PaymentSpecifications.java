package com.gabrielhalim.paymonitor.payment.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;

/**
 * Builds dynamic filters. Only the criteria that were provided end up in the SQL.
 * The time range is half-open: from is inclusive, to is exclusive.
 */
public final class PaymentSpecifications {

    private PaymentSpecifications() {
    }

    public static Specification<PaymentTransaction> filter(PaymentStatus status, String provider,
                                                           Instant from, Instant to) {
        List<Specification<PaymentTransaction>> parts = new ArrayList<>();

        if (status != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (provider != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("provider"), provider));
        }
        if (from != null) {
            parts.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from));
        }
        if (to != null) {
            parts.add((root, query, cb) -> cb.lessThan(root.<Instant>get("createdAt"), to));
        }
        return Specification.allOf(parts);
    }
}