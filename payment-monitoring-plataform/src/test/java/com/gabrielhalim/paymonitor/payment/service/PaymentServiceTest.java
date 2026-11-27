package com.gabrielhalim.paymonitor.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.springframework.context.ApplicationEventPublisher;

import com.gabrielhalim.paymonitor.payment.event.PaymentRegisteredEvent;
import com.gabrielhalim.paymonitor.payment.event.PaymentStatusChangedEvent;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.gabrielhalim.paymonitor.payment.config.ProviderProperties;
import com.gabrielhalim.paymonitor.payment.dto.PaymentResponse;
import com.gabrielhalim.paymonitor.payment.dto.RegisterPaymentRequest;
import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatusHistory;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;
import com.gabrielhalim.paymonitor.payment.exception.IdempotencyKeyConflictException;
import com.gabrielhalim.paymonitor.payment.exception.InvalidStatusTransitionException;
import com.gabrielhalim.paymonitor.payment.exception.PaymentNotFoundException;
import com.gabrielhalim.paymonitor.payment.exception.UnknownProviderException;
import com.gabrielhalim.paymonitor.payment.repository.PaymentStatusHistoryRepository;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    @Mock
    PaymentTransactionRepository payments;

    @Mock
    PaymentStatusHistoryRepository history;

    @Mock
    ApplicationEventPublisher events;

    PaymentService service;

    @BeforeEach
    void setUp() {
        service = new PaymentService(
                payments,
                history,
                new ProviderProperties(List.of("PAYFAST", "PAYSAFE")),
                Clock.fixed(NOW, ZoneOffset.UTC),
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                events);
    }

    private RegisterPaymentRequest request() {
        return new RegisterPaymentRequest(new BigDecimal("150.00"), "BRL", PaymentMethod.PIX, "payfast");
    }

    private PaymentTransaction existingPayment() {
        return PaymentTransaction.register(
                new BigDecimal("150.0"), "BRL", PaymentMethod.PIX, "PAYFAST", "key-1", NOW.minusSeconds(60));
    }

    @Test
    void registersNewPaymentAndRecordsInitialHistory() {
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());

        RegistrationResult result = service.register(request(), "key-1");

        assertThat(result.created()).isTrue();
        assertThat(result.payment().status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(result.payment().provider()).isEqualTo("PAYFAST");
        assertThat(result.payment().createdAt()).isEqualTo(NOW);

        ArgumentCaptor<PaymentStatusHistory> captor = ArgumentCaptor.forClass(PaymentStatusHistory.class);
        verify(history).save(captor.capture());
        assertThat(captor.getValue().getFromStatus()).isNull();
        assertThat(captor.getValue().getToStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void rejectsUnknownProviderBeforeTouchingTheDatabase() {
        RegisterPaymentRequest unknown =
                new RegisterPaymentRequest(new BigDecimal("10"), "BRL", PaymentMethod.PIX, "NOPE");

        assertThatThrownBy(() -> service.register(unknown, "key-1"))
                .isInstanceOf(UnknownProviderException.class);

        verify(payments, never()).saveAndFlush(any());
    }

    @Test
    void replaysOriginalPaymentWhenSameKeyAndSameContent() {
        PaymentTransaction original = existingPayment();
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.of(original));

        RegistrationResult result = service.register(request(), "key-1");

        assertThat(result.created()).isFalse();
        assertThat(result.payment().id()).isEqualTo(original.getId());
        verify(payments, never()).saveAndFlush(any());
        verify(history, never()).save(any());
    }

    @Test
    void rejectsSameKeyWithDifferentContent() {
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.of(existingPayment()));
        RegisterPaymentRequest different =
                new RegisterPaymentRequest(new BigDecimal("999.00"), "BRL", PaymentMethod.PIX, "PAYFAST");

        assertThatThrownBy(() -> service.register(different, "key-1"))
                .isInstanceOf(IdempotencyKeyConflictException.class);
    }

    @Test
    void returnsTheWinnerWhenAConcurrentRequestInsertedFirst() {
        PaymentTransaction winner = existingPayment();
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.empty(), Optional.of(winner));
        when(payments.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));

        RegistrationResult result = service.register(request(), "key-1");

        assertThat(result.created()).isFalse();
        assertThat(result.payment().id()).isEqualTo(winner.getId());
        verify(history, never()).save(any());
    }

    @Test
    void rethrowsIntegrityErrorsThatAreNotIdempotencyRaces() {
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.empty(), Optional.empty());
        when(payments.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("some other constraint"));

        assertThatThrownBy(() -> service.register(request(), "key-1"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void updateStatusAppliesTransitionAndRecordsHistory() {
        PaymentTransaction payment = existingPayment();
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));

        PaymentResponse response = service.updateStatus(payment.getId(), PaymentStatus.PROCESSING, null, null);

        assertThat(response.status()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(response.updatedAt()).isEqualTo(NOW);

        ArgumentCaptor<PaymentStatusHistory> captor = ArgumentCaptor.forClass(PaymentStatusHistory.class);
        verify(history).save(captor.capture());
        assertThat(captor.getValue().getFromStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(captor.getValue().getToStatus()).isEqualTo(PaymentStatus.PROCESSING);
    }

    @Test
    void updateStatusWithInvalidTransitionWritesNoHistory() {
        PaymentTransaction payment = existingPayment();
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> service.updateStatus(payment.getId(), PaymentStatus.APPROVED, null, null))
                .isInstanceOf(InvalidStatusTransitionException.class);

        verify(history, never()).save(any());
    }

    @Test
    void updateStatusOfUnknownPaymentFails() {
        UUID id = UUID.randomUUID();
        when(payments.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateStatus(id, PaymentStatus.PROCESSING, null, null))
                .isInstanceOf(PaymentNotFoundException.class);
    }

    @Test
    void getOfUnknownPaymentFails() {
        UUID id = UUID.randomUUID();
        when(payments.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id)).isInstanceOf(PaymentNotFoundException.class);
    }
    @Test
    void registrationPublishesAnEventWithTheNormalizedProvider() {
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());

        service.register(request(), "key-1");

        ArgumentCaptor<PaymentRegisteredEvent> captor = ArgumentCaptor.forClass(PaymentRegisteredEvent.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().provider()).isEqualTo("PAYFAST");
        assertThat(captor.getValue().method()).isEqualTo(PaymentMethod.PIX);
    }

    @Test
    void replayPublishesNoEvent() {
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.of(existingPayment()));

        service.register(request(), "key-1");

        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void statusChangePublishesAnEventDescribingTheTransition() {
        PaymentTransaction payment = existingPayment();
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));

        service.updateStatus(payment.getId(), PaymentStatus.PROCESSING, null, null);

        ArgumentCaptor<PaymentStatusChangedEvent> captor = ArgumentCaptor.forClass(PaymentStatusChangedEvent.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().from()).isEqualTo(PaymentStatus.PENDING);
        assertThat(captor.getValue().to()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(captor.getValue().processingTimeMs()).isNull();
    }

    @Test
    void invalidTransitionPublishesNoEvent() {
        PaymentTransaction payment = existingPayment();
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> service.updateStatus(payment.getId(), PaymentStatus.APPROVED, null, null))
                .isInstanceOf(InvalidStatusTransitionException.class);

        verify(events, never()).publishEvent(any(Object.class));
    }
}