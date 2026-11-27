package com.gabrielhalim.paymonitor.payment.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Append-only audit record of one status change of a payment. */
@Entity
@Table(name = "transaction_status_history")
public class PaymentStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20, updatable = false)
    private PaymentStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20, updatable = false)
    private PaymentStatus toStatus;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    protected PaymentStatusHistory() {
    }

    public static PaymentStatusHistory of(UUID transactionId, PaymentStatus from, PaymentStatus to, Instant changedAt) {
        PaymentStatusHistory entry = new PaymentStatusHistory();
        entry.transactionId = transactionId;
        entry.fromStatus = from;
        entry.toStatus = to;
        entry.changedAt = changedAt;
        return entry;
    }

    public Long getId() { return id; }
    public UUID getTransactionId() { return transactionId; }
    public PaymentStatus getFromStatus() { return fromStatus; }
    public PaymentStatus getToStatus() { return toStatus; }
    public Instant getChangedAt() { return changedAt; }
}