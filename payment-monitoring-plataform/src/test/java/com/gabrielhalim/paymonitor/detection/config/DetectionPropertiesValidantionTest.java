package com.gabrielhalim.paymonitor.detection.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class DetectionPropertiesValidationTest {

    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);

    @Test
    void acceptsTheShippedDefaults() {
        assertThatCode(() -> {
            new FailureRateProperties(FIVE_MINUTES, 20, 0.10, 0.20, 0.40);
            new TimeoutBurstProperties(FIVE_MINUTES, 5, 15);
            new HighLatencyProperties(FIVE_MINUTES, 20, 3000, 6000);
            new ConsecutiveFailuresProperties(10, Duration.ofMinutes(15));
        }).doesNotThrowAnyException();
    }

    @Test
    void rejectsFailureRateThresholdsOutOfOrder() {
        assertThatThrownBy(() -> new FailureRateProperties(FIVE_MINUTES, 20, 0.30, 0.20, 0.40))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FailureRateProperties(FIVE_MINUTES, 20, 0.10, 0.20, 1.5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsAZeroOrMissingWindow() {
        assertThatThrownBy(() -> new FailureRateProperties(Duration.ZERO, 20, 0.10, 0.20, 0.40))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TimeoutBurstProperties(null, 5, 15))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsAMinimumSampleBelowOne() {
        assertThatThrownBy(() -> new FailureRateProperties(FIVE_MINUTES, 0, 0.10, 0.20, 0.40))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HighLatencyProperties(FIVE_MINUTES, 0, 3000, 6000))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsHighBelowMedium() {
        assertThatThrownBy(() -> new TimeoutBurstProperties(FIVE_MINUTES, 15, 5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HighLatencyProperties(FIVE_MINUTES, 20, 6000, 3000))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aSingleFailureIsNotAStreak() {
        assertThatThrownBy(() -> new ConsecutiveFailuresProperties(1, Duration.ofMinutes(15)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}