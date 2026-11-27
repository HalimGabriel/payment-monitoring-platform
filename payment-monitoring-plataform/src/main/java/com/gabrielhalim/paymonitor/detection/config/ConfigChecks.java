package com.gabrielhalim.paymonitor.detection.config;

import java.time.Duration;

/** Fail-fast checks shared by the detection properties. A bad value stops the application at startup. */
final class ConfigChecks {

    private ConfigChecks() {
    }

    static Duration positive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be a positive duration");
        }
        return value;
    }

    static void atLeast(long value, long minimum, String name) {
        if (value < minimum) {
            throw new IllegalArgumentException(name + " must be at least " + minimum);
        }
    }
}