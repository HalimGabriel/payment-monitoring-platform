package com.gabrielhalim.paymonitor.detection.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paymonitor.detection.consecutive-failures")
public record ConsecutiveFailuresProperties(int count, Duration lookback) {

    public ConsecutiveFailuresProperties {
        ConfigChecks.atLeast(count, 2, "consecutive-failures.count");
        lookback = ConfigChecks.positive(lookback, "consecutive-failures.lookback");
    }
}