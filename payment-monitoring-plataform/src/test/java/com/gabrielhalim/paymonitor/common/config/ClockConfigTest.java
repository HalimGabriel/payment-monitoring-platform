package com.gabrielhalim.paymonitor.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class ClockConfigTest {

    private final Clock clock = new ClockConfig().clock();

    @Test
    void neverExposesSubMicrosecondPrecision() {
        for (int i = 0; i < 1_000; i++) {
            assertThat(Instant.now(clock).getNano() % 1_000).isZero();
        }
    }

    @Test
    void runsInUtc() {
        assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
    }
}