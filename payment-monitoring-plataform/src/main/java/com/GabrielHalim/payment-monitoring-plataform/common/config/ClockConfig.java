package com.GabrielHalim.payment-monitoring-plataform.common.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Exposes a single UTC Clock bean.
 * All time-dependent code (detection windows, timestamps) must inject Clock
 * instead of calling Instant.now(), so tests can use a fixed clock.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}