package com.gabrielhalim.paymonitor.detection.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paymonitor.detection.high-latency")
public record HighLatencyProperties(Duration window, int minSample, long mediumMs, long highMs) {

    public HighLatencyProperties {
        window = ConfigChecks.positive(window, "high-latency.window");
        ConfigChecks.atLeast(minSample, 1, "high-latency.min-sample");
        ConfigChecks.atLeast(mediumMs, 1, "high-latency.medium-ms");
        ConfigChecks.atLeast(highMs, mediumMs, "high-latency.high-ms");
    }
}