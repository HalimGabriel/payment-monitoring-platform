package com.gabrielhalim.paymonitor.monitoring;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.gabrielhalim.paymonitor.payment.config.ProviderProperties;
import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.event.PaymentRegisteredEvent;
import com.gabrielhalim.paymonitor.payment.event.PaymentStatusChangedEvent;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * Turns payment domain events into Prometheus metrics.
 *
 * Labels are always bounded (provider validated against configuration, enums for method and status).
 * NEVER add an unbounded value such as a payment id: every distinct value creates a new time series.
 *
 * Listeners run AFTER_COMMIT so a transition rolled back by the database (e.g. optimistic locking) is never
 * counted, and they swallow their own errors: monitoring must never break a payment.
 */
@Component
public class PaymentMetrics {

    static final String REGISTERED = "payments.registered";
    static final String COMPLETED = "payments.completed";
    static final String DURATION = "payments.processing.duration";

    private static final Logger log = LoggerFactory.getLogger(PaymentMetrics.class);

    private static final Duration[] LATENCY_BUCKETS = {
            Duration.ofMillis(100), Duration.ofMillis(250), Duration.ofMillis(500), Duration.ofSeconds(1),
            Duration.ofMillis(2500), Duration.ofSeconds(5), Duration.ofSeconds(10), Duration.ofSeconds(30)
    };

    private final MeterRegistry registry;

    public PaymentMetrics(MeterRegistry registry, ProviderProperties providers) {
        this.registry = registry;

        // Pre-register every series at zero, so rate()/increase() see the first event and panels show 0 instead of "no data".
        for (String provider : providers.allowed()) {
            for (PaymentMethod method : PaymentMethod.values()) {
                registered(provider, method.name());
            }
            for (PaymentStatus status : PaymentStatus.values()) {
                if (status.isTerminal()) {
                    completed(provider, status);
                }
            }
            for (PaymentStatus status : PaymentStatus.PROVIDER_OUTCOMES) {
                duration(provider, status);
            }
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRegistered(PaymentRegisteredEvent event) {
        safely(() -> registered(event.provider(), event.method().name()).increment());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStatusChanged(PaymentStatusChangedEvent event) {
        if (!event.to().isTerminal()) {
            return;
        }
        safely(() -> {
            completed(event.provider(), event.to()).increment();
            // Latency only for outcomes the provider produced; a cancellation says nothing about its speed.
            if (PaymentStatus.PROVIDER_OUTCOMES.contains(event.to()) && event.processingTimeMs() != null) {
                duration(event.provider(), event.to()).record(event.processingTimeMs(), TimeUnit.MILLISECONDS);
            }
        });
    }

    private Counter registered(String provider, String method) {
        return Counter.builder(REGISTERED)
                .description("Payments registered")
                .tag("provider", provider)
                .tag("method", method)
                .register(registry);
    }

    private Counter completed(String provider, PaymentStatus status) {
        return Counter.builder(COMPLETED)
                .description("Payments that reached a final status")
                .tag("provider", provider)
                .tag("status", status.name())
                .register(registry);
    }

    private Timer duration(String provider, PaymentStatus status) {
        return Timer.builder(DURATION)
                .description("Time from registration to the final status")
                .tag("provider", provider)
                .tag("status", status.name())
                .serviceLevelObjectives(LATENCY_BUCKETS)
                .register(registry);
    }

    private void safely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.warn("Could not record payment metric", e);
        }
    }
}