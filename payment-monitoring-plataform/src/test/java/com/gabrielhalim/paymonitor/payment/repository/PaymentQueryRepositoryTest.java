package com.gabrielhalim.paymonitor.payment.repository;

import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.APPROVED;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.CANCELLED;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.FAILED;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.PENDING;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.PROCESSING;
import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.TIMEOUT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.gabrielhalim.paymonitor.TestcontainersConfiguration;
import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PaymentQueryRepositoryTest {

    private static final Instant T0 = Instant.parse("2026-11-25T10:00:00Z");

    @Autowired
    PaymentTransactionRepository payments;

    @Autowired
    PaymentStatusHistoryRepository history;

    @Autowired
    PaymentStatsRepository stats;

    /*
     * Seed data (minute offset from T0, final status, processing time):
     *   k1 PAYFAST +0  APPROVED  1000ms
     *   k2 PAYFAST +1  FAILED    2000ms
     *   k3 PAYFAST +2  TIMEOUT  15000ms
     *   k4 PAYSAFE +3  APPROVED  3000ms
     *   k5 PAYSAFE +4  PENDING
     *   k6 PAYFAST +5  CANCELLED   40ms  (must never influence the average)
     */
    @BeforeEach
    void seed() {
        history.deleteAll();
        payments.deleteAll();

        save("PAYFAST", "k1", 0, APPROVED, 1000);
        save("PAYFAST", "k2", 1, FAILED, 2000);
        save("PAYFAST", "k3", 2, TIMEOUT, 15000);
        save("PAYSAFE", "k4", 3, APPROVED, 3000);
        save("PAYSAFE", "k5", 4, PENDING, 0);
        save("PAYFAST", "k6", 5, CANCELLED, 40);
    }

    private void save(String provider, String key, int minuteOffset, PaymentStatus finalStatus, long durationMs) {
        Instant created = T0.plus(minuteOffset, ChronoUnit.MINUTES);
        PaymentTransaction payment = PaymentTransaction.register(
                new BigDecimal("100.00"), "BRL", PaymentMethod.PIX, provider, key, created);

        if (finalStatus != PENDING) {
            payment.transitionTo(PROCESSING, created.plusMillis(10), null, null);
            payment.transitionTo(finalStatus, created.plusMillis(durationMs), "ERR", "error");
        }
        payments.save(payment);
    }

    private Page<PaymentTransaction> find(PaymentStatus status, String provider, Instant from, Instant to) {
        return payments.findAll(PaymentSpecifications.filter(status, provider, from, to), PageRequest.of(0, 50));
    }

    @Test
    void filtersByStatus() {
        assertThat(find(FAILED, null, null, null).getContent())
                .extracting(PaymentTransaction::getIdempotencyKey)
                .containsExactly("k2");
    }

    @Test
    void filtersByProvider() {
        assertThat(find(null, "PAYFAST", null, null).getContent())
                .extracting(PaymentTransaction::getIdempotencyKey)
                .containsExactlyInAnyOrder("k1", "k2", "k3", "k6");
    }

    @Test
    void dateRangeIsInclusiveOnFromAndExclusiveOnTo() {
        Instant from = T0.plus(1, ChronoUnit.MINUTES);
        Instant to = T0.plus(3, ChronoUnit.MINUTES);

        // k2 is exactly at 'from' (included); k4 is exactly at 'to' (excluded).
        assertThat(find(null, null, from, to).getContent())
                .extracting(PaymentTransaction::getIdempotencyKey)
                .containsExactlyInAnyOrder("k2", "k3");
    }

    @Test
    void combinesFilters() {
        Instant from = T0.plus(1, ChronoUnit.MINUTES);

        assertThat(find(null, "PAYFAST", from, null).getContent())
                .extracting(PaymentTransaction::getIdempotencyKey)
                .containsExactlyInAnyOrder("k2", "k3", "k6");
    }

    @Test
    void paginatesAndSorts() {
        Page<PaymentTransaction> page = payments.findAll(
                PaymentSpecifications.filter(null, null, null, null),
                PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "createdAt")));

        assertThat(page.getContent()).extracting(PaymentTransaction::getIdempotencyKey).containsExactly("k6", "k5");
        assertThat(page.getTotalElements()).isEqualTo(6);
        assertThat(page.getTotalPages()).isEqualTo(3);
    }

    @Test
    void countsPaymentsPerStatus() {
        Map<PaymentStatus, Long> counts = stats.countByStatus(PaymentSpecifications.filter(null, null, null, null));

        assertThat(counts)
                .containsEntry(APPROVED, 2L)
                .containsEntry(FAILED, 1L)
                .containsEntry(TIMEOUT, 1L)
                .containsEntry(PENDING, 1L)
                .containsEntry(CANCELLED, 1L)
                .doesNotContainKey(PROCESSING);
    }

    @Test
    void countsRespectTheProviderFilter() {
        Map<PaymentStatus, Long> counts = stats.countByStatus(PaymentSpecifications.filter(null, "PAYFAST", null, null));

        assertThat(counts)
                .containsEntry(APPROVED, 1L)
                .containsEntry(FAILED, 1L)
                .containsEntry(TIMEOUT, 1L)
                .containsEntry(CANCELLED, 1L)
                .doesNotContainKey(PENDING);
    }

    @Test
    void averageProcessingTimeIgnoresCancelledAndUnfinishedPayments() {
        // (1000 + 2000 + 15000 + 3000) / 4. The cancelled payment (40ms) is excluded.
        Double all = stats.averageProcessingTimeMs(PaymentSpecifications.filter(null, null, null, null));
        // (1000 + 2000 + 15000) / 3
        Double payfast = stats.averageProcessingTimeMs(PaymentSpecifications.filter(null, "PAYFAST", null, null));

        assertThat(all).isCloseTo(5250.0, within(0.01));
        assertThat(payfast).isCloseTo(6000.0, within(0.01));
    }

    @Test
    void averageIsNullWhenNothingMatches() {
        assertThat(stats.averageProcessingTimeMs(PaymentSpecifications.filter(null, "NOPE", null, null))).isNull();
    }
}