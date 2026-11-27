package com.gabrielhalim.paymonitor.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import com.gabrielhalim.paymonitor.common.dto.PageResponse;
import com.gabrielhalim.paymonitor.common.exception.InvalidRequestException;
import com.gabrielhalim.paymonitor.payment.dto.PaymentResponse;
import com.gabrielhalim.paymonitor.payment.dto.PaymentStatsResponse;
import com.gabrielhalim.paymonitor.payment.entity.PaymentMethod;
import com.gabrielhalim.paymonitor.payment.entity.PaymentStatus;
import com.gabrielhalim.paymonitor.payment.entity.PaymentTransaction;
import com.gabrielhalim.paymonitor.payment.repository.PaymentStatsRepository;
import com.gabrielhalim.paymonitor.payment.repository.PaymentTransactionRepository;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("unchecked")
class PaymentQueryServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    @Mock
    PaymentTransactionRepository payments;

    @Mock
    PaymentStatsRepository statsRepository;

    PaymentQueryService service;

    @BeforeEach
    void setUp() {
        service = new PaymentQueryService(payments, statsRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void rejectsSortingByFieldOutsideTheAllowedList() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by("idempotencyKey"));

        assertThatThrownBy(() -> service.list(null, null, null, null, pageable))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("idempotencyKey");

        verifyNoInteractions(payments);
    }

    @Test
    void rejectsInvertedDateRangeInListing() {
        Instant from = NOW;
        Instant to = NOW.minusSeconds(60);

        assertThatThrownBy(() -> service.list(null, null, from, to, PageRequest.of(0, 20)))
                .isInstanceOf(InvalidRequestException.class);

        verifyNoInteractions(payments);
    }

    @Test
    void listingAddsIdAsTieBreakerAndMapsToResponses() {
        PaymentTransaction payment = PaymentTransaction.register(
                new BigDecimal("10.00"), "BRL", PaymentMethod.PIX, "PAYFAST", "k", NOW);
        when(payments.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(payment), PageRequest.of(0, 20), 1));

        PageResponse<PaymentResponse> result = service.list(
                null, "payfast", null, null, PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt")));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(payments).findAll(any(Specification.class), captor.capture());
        assertThat(captor.getValue().getSort().getOrderFor("createdAt")).isNotNull();
        assertThat(captor.getValue().getSort().getOrderFor("id")).isNotNull();

        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).provider()).isEqualTo("PAYFAST");
    }

    @Test
    void statsDefaultToTheLast24HoursAndNormalizeProvider() {
        when(statsRepository.countByStatus(any()))
                .thenReturn(Map.of(PaymentStatus.APPROVED, 8L, PaymentStatus.FAILED, 2L));
        when(statsRepository.averageProcessingTimeMs(any())).thenReturn(1234.5678);

        PaymentStatsResponse stats = service.stats("payfast", null, null);

        assertThat(stats.to()).isEqualTo(NOW);
        assertThat(stats.from()).isEqualTo(NOW.minus(PaymentQueryService.DEFAULT_STATS_WINDOW));
        assertThat(stats.provider()).isEqualTo("PAYFAST");
        assertThat(stats.failureRate()).isEqualTo(0.2);
        assertThat(stats.averageProcessingTimeMs()).isEqualTo(1234.57);
    }

    @Test
    void statsRejectInvertedRange() {
        assertThatThrownBy(() -> service.stats(null, NOW, NOW.minusSeconds(1)))
                .isInstanceOf(InvalidRequestException.class);

        verifyNoInteractions(statsRepository);
    }
}