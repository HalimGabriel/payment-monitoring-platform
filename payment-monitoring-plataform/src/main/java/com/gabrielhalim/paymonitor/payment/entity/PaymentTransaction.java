package com.gabrielhalim.paymonitor.payment.entity;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.math.RoundingMode;

import com.gabrielhalim.paymonitor.payment.exception.InvalidStatusTransitionException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A payment reported to the platform. State changes go through {@link #transitionTo},
 * which enforces the state machine. There are intentionally no setters.
 */
@Entity
@Table(name = "payment_transaction")
public class PaymentTransaction {

    @Id
    private UUID id;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 30)
    private PaymentMethod paymentMethod;

    @Column(nullable = false, length = 50)
    private String provider;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "idempotency_key", nullable = false, length = 100, updatable = false)
    private String idempotencyKey;

    @Column(name = "error_code", length = 50)
    private String errorCode;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "processing_time_ms")
    private Integer processingTimeMs;

    @Version
    private Long version;

    /** Required by JPA. Not for application code. */
    protected PaymentTransaction() {
    }

    public static PaymentTransaction register(BigDecimal amount, String currency, PaymentMethod paymentMethod,
                                              String provider, String idempotencyKey, Instant now) {
        PaymentTransaction payment = new PaymentTransaction();
        payment.id = UUID.randomUUID();
        payment.amount = amount.setScale(4, RoundingMode.UNNECESSARY);
        payment.currency = currency;
        payment.paymentMethod = paymentMethod;
        payment.provider = provider;
        payment.idempotencyKey = idempotencyKey;
        payment.status = PaymentStatus.PENDING;
        payment.createdAt = now;
        payment.updatedAt = now;
        return payment;
    }

    /**
     * Moves the payment to a new status if the state machine allows it.
     * Terminal statuses also record completion time and total processing time.
     */
    public void transitionTo(PaymentStatus target, Instant now, String errorCode, String errorMessage) {
        if (!status.canTransitionTo(target)) {
            throw new InvalidStatusTransitionException(id, status, target);
        }
        this.status = target;
        this.updatedAt = now;

        if (target.isTerminal()) {
            this.completedAt = now;
            long elapsedMs = Duration.between(createdAt, now).toMillis();
            this.processingTimeMs = (int) Math.min(elapsedMs, Integer.MAX_VALUE);
        }
        if (target == PaymentStatus.FAILED || target == PaymentStatus.TIMEOUT) {
            this.errorCode = errorCode;
            this.errorMessage = errorMessage;
        }
    }

    public UUID getId() { return id; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public String getProvider() { return provider; }
    public PaymentStatus getStatus() { return status; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getErrorCode() { return errorCode; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Integer getProcessingTimeMs() { return processingTimeMs; }
    public Long getVersion() { return version; }
}