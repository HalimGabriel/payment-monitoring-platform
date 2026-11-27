package com.gabrielhalim.paymonitor.detection.rule;

import java.time.Duration;
import java.util.Locale;

/** Text helpers shared by the rules. Always Locale.ROOT: messages must not depend on the server's language. */
final class Windows {

    private Windows() {
    }

    static String describe(Duration duration) {
        long seconds = duration.toSeconds();
        if (seconds % 60 == 0) {
            long minutes = seconds / 60;
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
        return seconds + " seconds";
    }

    static String percent(double fraction) {
        return String.format(Locale.ROOT, "%.1f%%", fraction * 100);
    }
}