package com.gabrielhalim.paymonitor.payment.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import com.gabrielhalim.paymonitor.TestcontainersConfiguration;
import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PaymentTransactionRepositoryTest {

    private static final Instant T0 = Instant.parse("2026-11-25T10:00:00Z");

    @Autowired
    PaymentTransactionRepository transactions;

    @Autowired
    PaymentStatusHistoryRepository history;

    @BeforeEach
    void cleanDatabase() {
        history.deleteAll();
        transactions.deleteAll();
    }

    private PaymentTransaction payment(String idempotencyKey) {
        return PaymentTransaction.register(
                new BigDecimal("150.00"), "BRL", PaymentMethod.PIX, "PAYFAST", idempotencyKey, T0);
    }

    @Test
    void savesAndReloadsWithoutLosingData() {
        PaymentTransaction saved = transactions.saveAndFlush(payment("key-1"));

        PaymentTransaction loaded = transactions.findById(saved.getId()).orElseThrow();

        assertThat(loaded.getAmount()).isEqualByComparingTo("150.00");
        assertThat(loaded.getCurrency()).isEqualTo("BRL");
        assertThat(loaded.getPaymentMethod()).isEqualTo(PaymentMethod.PIX);
        assertThat(loaded.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(loaded.getCreatedAt()).isEqualTo(T0);
        assertThat(loaded.getVersion()).isNotNull();
    }

    @Test
    void findsPaymentByIdempotencyKey() {
        PaymentTransaction saved = transactions.saveAndFlush(payment("key-abc"));

        assertThat(transactions.findByIdempotencyKey("key-abc"))
                .hasValueSatisfying(found -> assertThat(found.getId()).isEqualTo(saved.getId()));
        assertThat(transactions.findByIdempotencyKey("missing")).isEmpty();
    }

    @Test
    void databaseRejectsDuplicateIdempotencyKey() {
        transactions.saveAndFlush(payment("same-key"));

        assertThatThrownBy(() -> transactions.saveAndFlush(payment("same-key")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRejectsInvalidCurrencyFormat() {
        PaymentTransaction invalid = PaymentTransaction.register(
                new BigDecimal("10.00"), "brl", PaymentMethod.PIX, "PAYFAST", "key-currency", T0);

        assertThatThrownBy(() -> transactions.saveAndFlush(invalid))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void concurrentUpdateOfTheSamePaymentIsDetected() {
        PaymentTransaction saved = transactions.saveAndFlush(payment("key-lock"));

        // Two clients load the same payment at the same time.
        PaymentTransaction copyA = transactions.findById(saved.getId()).orElseThrow();
        PaymentTransaction copyB = transactions.findById(saved.getId()).orElseThrow();

        copyA.transitionTo(PaymentStatus.PROCESSING, T0.plusSeconds(1), null, null);
        transactions.saveAndFlush(copyA);

        copyB.transitionTo(PaymentStatus.CANCELLED, T0.plusSeconds(2), null, null);

        assertThatThrownBy(() -> transactions.saveAndFlush(copyB))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}