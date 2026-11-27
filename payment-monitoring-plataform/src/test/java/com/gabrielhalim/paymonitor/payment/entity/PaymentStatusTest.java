package com.gabrielhalim.paymonitor.payment.entity;

import static com.gabrielhalim.paymonitor.payment.entity.PaymentStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

class PaymentStatusTest {

    static Stream<Arguments> validTransitions() {
        return Stream.of(
                Arguments.of(PENDING, PROCESSING),
                Arguments.of(PENDING, CANCELLED),
                Arguments.of(PROCESSING, APPROVED),
                Arguments.of(PROCESSING, FAILED),
                Arguments.of(PROCESSING, TIMEOUT),
                Arguments.of(PROCESSING, CANCELLED));
    }

    @ParameterizedTest
    @MethodSource("validTransitions")
    void allowsValidTransition(PaymentStatus from, PaymentStatus to) {
        assertThat(from.canTransitionTo(to)).isTrue();
    }

    @Test
    void rejectsEveryCombinationNotInTheValidList() {
        Set<String> valid = validTransitions()
                .map(args -> args.get()[0] + "->" + args.get()[1])
                .collect(Collectors.toSet());

        for (PaymentStatus from : PaymentStatus.values()) {
            for (PaymentStatus to : PaymentStatus.values()) {
                if (!valid.contains(from + "->" + to)) {
                    assertThat(from.canTransitionTo(to))
                            .as("%s -> %s should be rejected", from, to)
                            .isFalse();
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = { "APPROVED", "FAILED", "TIMEOUT", "CANCELLED" })
    void terminalStatesHaveNoTransitions(PaymentStatus status) {
        assertThat(status.isTerminal()).isTrue();
        assertThat(status.allowedTransitions()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = { "PENDING", "PROCESSING" })
    void activeStatesAreNotTerminal(PaymentStatus status) {
        assertThat(status.isTerminal()).isFalse();
    }
}