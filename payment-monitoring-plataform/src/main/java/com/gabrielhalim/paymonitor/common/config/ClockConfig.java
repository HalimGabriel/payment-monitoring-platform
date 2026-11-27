package com.gabrielhalim.paymonitor.common.config;

import java.time.Clock;
import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Exposes a single UTC Clock bean.
 * All time-dependent code (detection windows, timestamps) must inject Clock
 * instead of calling Instant.now(), so tests can use a fixed clock.
 *
 * The clock ticks in whole microseconds because PostgreSQL stores timestamps with
 * microsecond precision. Without this, a value returned right after saving (nanoseconds)
 * would differ from the same value read back from the database.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}