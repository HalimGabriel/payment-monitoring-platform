package com.gabrielhalim.paymonitor.detection.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paymonitor.detection.failure-rate")
public record FailureRateProperties(Duration window, int minSample, double mediumThreshold,
                                    double highThreshold, double criticalThreshold) {

    public FailureRateProperties {
        window = ConfigChecks.positive(window, "failure-rate.window");
        ConfigChecks.atLeast(minSample, 1, "failure-rate.min-sample");
        if (!(0 < mediumThreshold && mediumThreshold <= highThreshold
                && highThreshold <= criticalThreshold && criticalThreshold <= 1)) {
            throw new IllegalArgumentException(
                    "failure-rate thresholds must satisfy 0 < medium <= high <= critical <= 1");
        }
    }
}