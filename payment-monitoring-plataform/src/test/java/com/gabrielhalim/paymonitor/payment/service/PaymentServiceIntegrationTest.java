package com.gabrielhalim.paymonitor.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.gabrielhalim.paymonitor.TestcontainersConfiguration;
import com.gabrielhalim.paymonitor.payment.dto.PaymentResponse;
import com.gabrielhalim.paymonitor.payment.dto.RegisterPaymentRequest;
import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatusHistory;
import com.gabrielhalim.paymonitor.payment.exception.IdempotencyKeyConflictException;
import com.gabrielhalim.paymonitor.payment.exception.InvalidStatusTransitionException;
import com.gabrielhalim.paymonitor.payment.repository.PaymentStatusHistoryRepository;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PaymentServiceIntegrationTest {

    @Autowired
    PaymentService service;

    @Autowired
    PaymentTransactionRepository payments;

    @Autowired
    PaymentStatusHistoryRepository history;

    @BeforeEach
    void cleanDatabase() {
        history.deleteAll();
        payments.deleteAll();
    }

    private RegisterPaymentRequest request() {
        return new RegisterPaymentRequest(new BigDecimal("150.00"), "BRL", PaymentMethod.PIX, "PAYFAST");
    }

    @Test
    void registrationPersistsPaymentAndInitialHistory() {
        RegistrationResult result = service.register(request(), "key-1");

        assertThat(result.created()).isTrue();
        assertThat(payments.count()).isEqualTo(1);

        List<PaymentStatusHistory> entries =
                history.findByTransactionIdOrderByChangedAtAsc(result.payment().id());
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).getFromStatus()).isNull();
        assertThat(entries.get(0).getToStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void repeatedRegistrationWithSameKeyReturnsSamePayment() {
        RegistrationResult first = service.register(request(), "key-1");
        RegistrationResult second = service.register(request(), "key-1");

        assertThat(second.created()).isFalse();
        assertThat(second.payment().id()).isEqualTo(first.payment().id());
        assertThat(payments.count()).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentContentIsRejected() {
        service.register(request(), "key-1");
        RegisterPaymentRequest different =
                new RegisterPaymentRequest(new BigDecimal("999.00"), "BRL", PaymentMethod.PIX, "PAYFAST");

        assertThatThrownBy(() -> service.register(different, "key-1"))
                .isInstanceOf(IdempotencyKeyConflictException.class);
        assertThat(payments.count()).isEqualTo(1);
    }

    @Test
    void concurrentRegistrationsWithSameKeyCreateExactlyOnePayment() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<RegistrationResult>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return service.register(request(), "race-key");
            }));
        }
        start.countDown();

        List<RegistrationResult> results = new ArrayList<>();
        for (Future<RegistrationResult> future : futures) {
            results.add(future.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();

        UUID winnerId = results.get(0).payment().id();
        assertThat(results).filteredOn(RegistrationResult::created).hasSize(1);
        assertThat(results).allSatisfy(r -> assertThat(r.payment().id()).isEqualTo(winnerId));
        assertThat(payments.count()).isEqualTo(1);
        assertThat(history.count()).isEqualTo(1);
    }

    @Test
    void statusUpdatesBuildAnOrderedHistory() {
        UUID id = service.register(request(), "key-1").payment().id();

        service.updateStatus(id, PaymentStatus.PROCESSING, null, null);
        PaymentResponse approved = service.updateStatus(id, PaymentStatus.APPROVED, null, null);

        assertThat(approved.status()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(approved.completedAt()).isNotNull();
        assertThat(approved.processingTimeMs()).isNotNull();

        List<PaymentStatusHistory> entries = history.findByTransactionIdOrderByChangedAtAsc(id);
        assertThat(entries).extracting(PaymentStatusHistory::getToStatus)
                .containsExactly(PaymentStatus.PENDING, PaymentStatus.PROCESSING, PaymentStatus.APPROVED);
    }

    @Test
    void invalidTransitionLeavesPaymentAndHistoryUntouched() {
        UUID id = service.register(request(), "key-1").payment().id();
        service.updateStatus(id, PaymentStatus.PROCESSING, null, null);
        service.updateStatus(id, PaymentStatus.APPROVED, null, null);

        assertThatThrownBy(() -> service.updateStatus(id, PaymentStatus.FAILED, "X", "late failure"))
                .isInstanceOf(InvalidStatusTransitionException.class);

        assertThat(service.get(id).status()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(service.get(id).errorCode()).isNull();
        assertThat(history.findByTransactionIdOrderByChangedAtAsc(id)).hasSize(3);
    }
}