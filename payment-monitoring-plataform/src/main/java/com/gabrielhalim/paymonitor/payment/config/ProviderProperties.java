package com.gabrielhalim.paymonitor.payment.config;

import java.util.List;
import java.util.Locale;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Payment providers accepted by the platform, bound from paymonitor.providers.allowed.
 * Names are normalized to upper case so comparisons are case-insensitive.
 */
@ConfigurationProperties(prefix = "paymonitor.providers")
public record ProviderProperties(List<String> allowed) {

    public ProviderProperties {
        allowed = allowed == null
                ? List.of()
                : allowed.stream().map(p -> p.trim().toUpperCase(Locale.ROOT)).toList();
    }

    /** Expects an already normalized (trimmed, upper case) provider name. */
    public boolean isAllowed(String provider) {
        return allowed.contains(provider);
    }
}