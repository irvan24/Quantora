package com.quantora.backend.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lets Neon and Railway {@code DATABASE_URL} values boot the existing
 * {@code DB_URL} / {@code DB_USERNAME} / {@code DB_PASSWORD} settings.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String raw = DatabaseUrls.firstPresent(
                environment.getProperty("DB_URL"),
                environment.getProperty("DATABASE_URL"),
                environment.getProperty("SPRING_DATASOURCE_URL")
        );
        if (raw == null || raw.startsWith("jdbc:h2:")) {
            return;
        }
        DatabaseUrls.Parsed parsed = DatabaseUrls.parse(raw);
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("DB_URL", parsed.jdbcUrl());
        values.put("spring.datasource.url", parsed.jdbcUrl());
        if (isBlank(environment.getProperty("DB_USERNAME")) && parsed.username() != null) {
            values.put("DB_USERNAME", parsed.username());
            values.put("spring.datasource.username", parsed.username());
        }
        if (isBlank(environment.getProperty("DB_PASSWORD")) && parsed.password() != null) {
            values.put("DB_PASSWORD", parsed.password());
            values.put("spring.datasource.password", parsed.password());
        }
        environment.getPropertySources().addFirst(new MapPropertySource("quantoraDatabaseUrl", values));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
