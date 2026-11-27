package com.gabrielhalim.paymonitor.payment.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.gabrielhalim.paymonitor.payment.config.ProviderProperties;
import com.gabrielhalim.paymonitor.payment.dto.PaymentResponse;
import com.gabrielhalim.paymonitor.payment.dto.RegisterPaymentRequest;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatusHistory;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;
import com.gabrielhalim.paymonitor.payment.event.PaymentRegisteredEvent;
import com.gabrielhalim.paymonitor.payment.event.PaymentStatusChangedEvent;
import com.gabrielhalim.paymonitor.payment.exception.IdempotencyKeyConflictException;
import com.gabrielhalim.paymonitor.payment.exception.PaymentNotFoundException;
import com.gabrielhalim.paymonitor.payment.exception.UnknownProviderException;
import com.gabrielhalim.paymonitor.payment.repository.PaymentStatusHistoryRepository;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;

/**
 * Payment use cases: idempotent registration, lookup and status transitions.
 * Every status change is recorded in the history table in the same transaction, and a domain
 * event is published so other modules (monitoring, later detection) can react after the commit.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentTransactionRepository payments;
    private final PaymentStatusHistoryRepository history;
    private final ProviderProperties providers;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;

    public PaymentService(PaymentTransactionRepository payments, PaymentStatusHistoryRepository history,
                          ProviderProperties providers, Clock clock, TransactionTemplate tx, ApplicationEventPublisher events) {
        this.payments = payments;
        this.history = history;
        this.providers = providers;
        this.clock = clock;
        this.tx = tx;
        this.events = events;
    }

    /**
     * Registers a payment, or replays the original one if the idempotency key was already used
     * with the same content. Not annotated with @Transactional on purpose: when the unique
     * constraint rejects a concurrent duplicate, we must be outside the failed transaction
     * to look up the winning payment.
     */
    public RegistrationResult register(RegisterPaymentRequest request, String idempotencyKey) {
        String provider = normalizeProvider(request.provider());

        Optional<PaymentTransaction> existing = payments.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), request, provider, idempotencyKey);
        }

        try {
            PaymentTransaction created = tx.execute(status -> insertNew(request, provider, idempotencyKey));
            log.info("Payment registered id={} provider={} method={} currency={}",
                    created.getId(), provider, created.getPaymentMethod(), created.getCurrency());
            return new RegistrationResult(PaymentResponse.from(created), true);
        } catch (DataIntegrityViolationException e) {
            // A concurrent request with the same key committed first. The database decided the winner.
            PaymentTransaction winner = payments.findByIdempotencyKey(idempotencyKey).orElseThrow(() -> e);
            return replay(winner, request, provider, idempotencyKey);
        }
    }

    @Transactional(readOnly = true)
    public PaymentResponse get(UUID id) {
        return payments.findById(id)
                .map(PaymentResponse::from)
                .orElseThrow(() -> new PaymentNotFoundException(id));
    }

    /**
     * Moves a payment to a new status. The entity enforces the state machine; a concurrent
     * modification surfaces as an optimistic-locking failure when the transaction commits.
     */
    @Transactional
    public PaymentResponse updateStatus(UUID id, PaymentStatus target, String errorCode, String errorMessage) {
        PaymentTransaction payment = payments.findById(id)
                .orElseThrow(() -> new PaymentNotFoundException(id));

        PaymentStatus from = payment.getStatus();
        Instant now = Instant.now(clock);

        payment.transitionTo(target, now, errorCode, errorMessage);
        history.save(PaymentStatusHistory.of(id, from, target, now));
        events.publishEvent(new PaymentStatusChangedEvent(
                id, payment.getProvider(), from, target, payment.getProcessingTimeMs()));

        log.info("Payment status changed id={} from={} to={} provider={}",
                id, from, target, payment.getProvider());
        return PaymentResponse.from(payment);
    }

    private PaymentTransaction insertNew(RegisterPaymentRequest request, String provider, String idempotencyKey) {
        Instant now = Instant.now(clock);
        PaymentTransaction payment = PaymentTransaction.register(
                request.amount(), request.currency(), request.paymentMethod(), provider, idempotencyKey, now);

        payments.saveAndFlush(payment);
        history.save(PaymentStatusHistory.of(payment.getId(), null, PaymentStatus.PENDING, now));
        events.publishEvent(new PaymentRegisteredEvent(payment.getId(), provider, payment.getPaymentMethod()));
        return payment;
    }

    private RegistrationResult replay(PaymentTransaction existing, RegisterPaymentRequest request,
                                      String provider, String idempotencyKey) {
        boolean sameContent = existing.getAmount().compareTo(request.amount()) == 0
                && existing.getCurrency().equals(request.currency())
                && existing.getPaymentMethod() == request.paymentMethod()
                && existing.getProvider().equals(provider);

        if (!sameContent) {
            throw new IdempotencyKeyConflictException(idempotencyKey);
        }
        log.info("Idempotent replay id={} provider={}", existing.getId(), existing.getProvider());
        return new RegistrationResult(PaymentResponse.from(existing), false);
    }

    private String normalizeProvider(String raw) {
        String provider = raw.trim().toUpperCase(Locale.ROOT);
        if (!providers.isAllowed(provider)) {
            throw new UnknownProviderException(provider);
        }
        return provider;
    }
}