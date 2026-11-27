package com.gabrielhalim.paymonitor.payment.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.gabrielhalim.paymonitor.common.dto.PageResponse;
import com.gabrielhalim.paymonitor.common.exception.InvalidRequestException;
import com.gabrielhalim.paymonitor.payment.dto.PaymentResponse;
import com.gabrielhalim.paymonitor.payment.dto.PaymentStatsResponse;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;
import com.gabrielhalim.paymonitor.payment.repository.PaymentSpecifications;
import com.gabrielhalim.paymonitor.payment.repository.PaymentStatsRepository;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;

/** Read side of the payment module: filtered listing and statistics. */
@Service
@Transactional(readOnly = true)
public class PaymentQueryService {

    static final Duration DEFAULT_STATS_WINDOW = Duration.ofHours(24);
    private static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "updatedAt", "amount", "status", "provider");

    private final PaymentTransactionRepository payments;
    private final PaymentStatsRepository statsRepository;
    private final Clock clock;

    public PaymentQueryService(PaymentTransactionRepository payments, PaymentStatsRepository statsRepository,
                               Clock clock) {
        this.payments = payments;
        this.statsRepository = statsRepository;
        this.clock = clock;
    }

    public PageResponse<PaymentResponse> list(PaymentStatus status, String provider, Instant from, Instant to,
                                              Pageable pageable) {
        validateRange(from, to);
        validateSort(pageable.getSort());

        // "id" as tie-breaker keeps pagination stable when the sort field has duplicates.
        Pageable stable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                pageable.getSort().and(Sort.by("id")));

        Page<PaymentTransaction> page = payments.findAll(
                PaymentSpecifications.filter(status, normalize(provider), from, to), stable);
        return PageResponse.from(page.map(PaymentResponse::from));
    }

    public PaymentStatsResponse stats(String provider, Instant from, Instant to) {
        Instant end = to != null ? to : Instant.now(clock);
        Instant start = from != null ? from : end.minus(DEFAULT_STATS_WINDOW);
        validateRange(start, end);

        String normalizedProvider = normalize(provider);
        var filter = PaymentSpecifications.filter(null, normalizedProvider, start, end);

        return PaymentStatsResponse.of(start, end, normalizedProvider,
                statsRepository.countByStatus(filter),
                statsRepository.averageProcessingTimeMs(filter));
    }

    private static void validateRange(Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new InvalidRequestException("'from' must be before 'to'");
        }
    }

    private static void validateSort(Sort sort) {
        sort.forEach(order -> {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw new InvalidRequestException(
                        "Cannot sort by '%s'. Allowed fields: %s".formatted(order.getProperty(),
                                SORTABLE_FIELDS.stream().sorted().toList()));
            }
        });
    }

    private static String normalize(String provider) {
        return provider == null || provider.isBlank() ? null : provider.trim().toUpperCase(Locale.ROOT);
    }
}