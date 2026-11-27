package com.gabrielhalim.paymonitor.common.config;

import java.util.Locale;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.FixedLocaleResolver;

/**
 * Pins the API language to English. By default Spring uses the server's locale,
 * which made validation messages depend on the operating system language.
 * The bean name must be "localeResolver" for Spring MVC to pick it up.
 */
@Configuration
public class LocaleConfig {

    @Bean
    public LocaleResolver localeResolver() {
        return new FixedLocaleResolver(Locale.ENGLISH);
    }
}
