package com.gabrielhalim.paymonitor.monitoring;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

/**
 * Payments currently in flight (PENDING / PROCESSING), read from the database.
 *
 * A gauge is read on every Prometheus scrape, so querying the database there would tie the health of the
 * monitoring to the load of the database. Instead a scheduled job refreshes cached values.
 * The AtomicLongs are kept in a field on purpose: Micrometer holds gauge sources by weak reference,
 * and an unreferenced one would be garbage collected, silently freezing the gauge.
 */
@Component
public class PaymentGauges {

    private static final Logger log = LoggerFactory.getLogger(PaymentGauges.class);
    private static final List<PaymentStatus> IN_FLIGHT = List.of(PaymentStatus.PENDING, PaymentStatus.PROCESSING);

    private final PaymentTransactionRepository payments;
    private final Map<PaymentStatus, AtomicLong> values = new EnumMap<>(PaymentStatus.class);

    public PaymentGauges(MeterRegistry registry, PaymentTransactionRepository payments) {
        this.payments = payments;
        for (PaymentStatus status : IN_FLIGHT) {
            AtomicLong value = new AtomicLong();
            values.put(status, value);
            Gauge.builder("payments.in.flight", value, AtomicLong::get)
                    .description("Payments not yet in a final status")
                    .tag("status", status.name())
                    .register(registry);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        refresh();
    }

    @Scheduled(
            fixedDelayString = "${paymonitor.monitoring.gauge-refresh-ms:15000}",
            initialDelayString = "${paymonitor.monitoring.gauge-refresh-ms:15000}")
    public void refresh() {
        try {
            for (PaymentStatus status : IN_FLIGHT) {
                values.get(status).set(payments.countByStatus(status));
            }
        } catch (RuntimeException e) {
            // Keep the previous values: a failed refresh must not break the application.
            log.warn("Could not refresh in-flight payment gauges; keeping the previous values", e);
        }
    }
}