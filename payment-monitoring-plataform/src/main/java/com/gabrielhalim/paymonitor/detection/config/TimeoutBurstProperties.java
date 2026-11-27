package com.gabrielhalim.paymonitor.detection.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paymonitor.detection.timeout-burst")
public record TimeoutBurstProperties(Duration window, int mediumCount, int highCount) {

    public TimeoutBurstProperties {
        window = ConfigChecks.positive(window, "timeout-burst.window");
        ConfigChecks.atLeast(mediumCount, 1, "timeout-burst.medium-count");
        ConfigChecks.atLeast(highCount, mediumCount, "timeout-burst.high-count");
    }
}