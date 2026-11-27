package com.gabrielhalim.paymonitor.detection;

import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.APPROVED;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.CANCELLED;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.FAILED;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.TIMEOUT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.gabrielhalim.paymonitor.TestcontainersConfiguration;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.ProviderLatency;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.ProviderOutcomes;
import com.gabrielhalim.paymonitor.detection.PaymentWindowReader.RecentOutcome;
import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;
import com.gabrielhalim.paymonitor.payment.repository.PaymentStatusHistoryRepository;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class JpaPaymentWindowReaderTest {

    private static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");
    private static final Instant FROM = NOW.minus(Duration.ofMinutes(5));

    @Autowired
    PaymentWindowReader reader;

    @Autowired
    PaymentTransactionRepository payments;

    @Autowired
    PaymentStatusHistoryRepository history;

    private int sequence;
    private UUID approved1, approved2, approved3, failed1, timeout1, failedAtStart, approvedAtEnd;

    private UUID payment(String provider, PaymentStatus finalStatus, Instant completedAt, long durationMs) {
        Instant created = completedAt.minusMillis(durationMs);
        PaymentTransaction payment = PaymentTransaction.register(
                new BigDecimal("10.00"), "BRL", PaymentMethod.PIX, provider, "key-" + sequence++, created);
        payment.transitionTo(PaymentStatus.PROCESSING, created.plusMillis(1), null, null);
        payment.transitionTo(finalStatus, completedAt, "ERR", "error");
        return payments.save(payment).getId();
    }

    @BeforeEach
    void seed() {
        history.deleteAll();
        payments.deleteAll();
        sequence = 0;

        // PAYFAST inside the window [FROM, NOW)
        approved1 = payment("PAYFAST", APPROVED, NOW.minusSeconds(10), 100);
        approved2 = payment("PAYFAST", APPROVED, NOW.minusSeconds(20), 200);
        approved3 = payment("PAYFAST", APPROVED, NOW.minusSeconds(30), 300);
        failed1 = payment("PAYFAST", FAILED, NOW.minusSeconds(40), 500);
        timeout1 = payment("PAYFAST", TIMEOUT, NOW.minusSeconds(50), 15_000);
        failedAtStart = payment("PAYFAST", FAILED, FROM, 500);           // exactly at the start: included

        // PAYFAST outside the window
        payment("PAYFAST", FAILED, FROM.minusSeconds(1), 500);            // just before the start
        approvedAtEnd = payment("PAYFAST", APPROVED, NOW, 100);           // exactly at the end: excluded

        // PAYSAFE
        payment("PAYSAFE", APPROVED, NOW.minusSeconds(15), 1000);
        payment("PAYSAFE", APPROVED, NOW.minusSeconds(25), 5000);

        // never counted as provider outcomes
        payment("PAYSAFE", CANCELLED, NOW.minusSeconds(5), 50);
        payments.save(PaymentTransaction.register(
                new BigDecimal("10.00"), "BRL", PaymentMethod.PIX, "QUICKPAY", "key-pending", NOW.minusSeconds(5)));
    }

    @Test
    void outcomesAreCountedPerProviderWithAnInclusiveStartAndExclusiveEnd() {
        assertThat(reader.outcomesByProvider(FROM, NOW)).containsExactly(
                new ProviderOutcomes("PAYFAST", 3, 2, 1),
                new ProviderOutcomes("PAYSAFE", 2, 0, 0));
    }

    @Test
    void cancelledAndPendingPaymentsAreNotProviderOutcomes() {
        assertThat(reader.outcomesByProvider(FROM, NOW)).extracting(ProviderOutcomes::provider)
                .doesNotContain("QUICKPAY");
        assertThat(reader.outcomesByProvider(FROM, NOW))
                .filteredOn(o -> o.provider().equals("PAYSAFE")).singleElement()
                .satisfies(o -> assertThat(o.finalized()).isEqualTo(2));
    }

    @Test
    void approvedLatencyUsesThe95thPercentile() {
        List<ProviderLatency> latencies = reader.approvedLatencyByProvider(FROM, NOW);

        // PAYFAST [100, 200, 300] -> 200 + 0.9 * (300 - 200) = 290; PAYSAFE [1000, 5000] -> 1000 + 0.95 * 4000 = 4800
        assertThat(latencies).extracting(ProviderLatency::provider).containsExactly("PAYFAST", "PAYSAFE");
        assertThat(latencies.get(0).samples()).isEqualTo(3);
        assertThat(latencies.get(0).p95Ms()).isCloseTo(290.0, within(0.001));
        assertThat(latencies.get(1).samples()).isEqualTo(2);
        assertThat(latencies.get(1).p95Ms()).isCloseTo(4800.0, within(0.001));
    }

    @Test
    void latestOutcomesAreNewestFirstAndLimited() {
        List<RecentOutcome> latest = reader.latestOutcomes("PAYFAST", 3, FROM.minusSeconds(60));

        assertThat(latest).extracting(RecentOutcome::paymentId).containsExactly(approvedAtEnd, approved1, approved2);
    }

    @Test
    void latestOutcomesIgnoreEverythingBeforeTheLookback() {
        List<RecentOutcome> latest = reader.latestOutcomes("PAYFAST", 100, NOW.minusSeconds(35));

        assertThat(latest).extracting(RecentOutcome::paymentId)
                .containsExactly(approvedAtEnd, approved1, approved2, approved3);
    }

    @Test
    void paymentIdsFilterByStatusAndWindowNewestFirst() {
        Set<PaymentStatus> bad = Set.of(FAILED, TIMEOUT);

        assertThat(reader.paymentIds("PAYFAST", bad, FROM, NOW, 10))
                .containsExactly(failed1, timeout1, failedAtStart);
        assertThat(reader.paymentIds("PAYFAST", bad, FROM, NOW, 2)).containsExactly(failed1, timeout1);
        assertThat(reader.paymentIds("PAYFAST", Set.of(TIMEOUT), FROM, NOW, 10)).containsExactly(timeout1);
    }
}