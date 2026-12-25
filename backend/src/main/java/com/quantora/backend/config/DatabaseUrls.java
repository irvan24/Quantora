package com.quantora.backend.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Accepts the JDBC URL Spring already uses and the {@code postgres://} URLs
 * issued by Neon, Railway and similar hosts.
 */
public final class DatabaseUrls {

    private DatabaseUrls() {
    }

    public record Parsed(String jdbcUrl, String username, String password) {
    }

    public static Parsed parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Database URL is required");
        }
        String value = raw.trim();
        if (value.startsWith("jdbc:postgresql:")) {
            return new Parsed(ensureSsl(value), null, null);
        }
        if (value.startsWith("postgres://") || value.startsWith("postgresql://")) {
            return fromPostgresUri(value);
        }
        throw new IllegalArgumentException("Database URL must be a PostgreSQL JDBC or postgres:// URL");
    }

    public static String firstPresent(String... candidates) {
        if (candidates == null) {
            return null;
        }
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate.trim();
            }
        }
        return null;
    }

    private static Parsed fromPostgresUri(String value) {
        URI uri = URI.create(value);
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Database URL is missing a host");
        }
        String database = uri.getPath() == null ? "" : uri.getPath().replaceFirst("^/", "");
        if (database.isBlank()) {
            throw new IllegalArgumentException("Database URL is missing a database name");
        }
        int port = uri.getPort() > 0 ? uri.getPort() : 5432;
        Map<String, String> query = query(uri.getRawQuery());
        query.put("sslmode", enforcedSslMode(host, query.get("sslmode")));
        StringBuilder jdbc = new StringBuilder("jdbc:postgresql://")
                .append(host)
                .append(':')
                .append(port)
                .append('/')
                .append(database);
        if (!query.isEmpty()) {
            jdbc.append('?');
            boolean first = true;
            for (Map.Entry<String, String> entry : query.entrySet()) {
                if (!first) {
                    jdbc.append('&');
                }
                first = false;
                jdbc.append(entry.getKey()).append('=').append(entry.getValue());
            }
        }
        String username = null;
        String password = null;
        if (uri.getRawUserInfo() != null) {
            String[] parts = uri.getRawUserInfo().split(":", 2);
            username = decode(parts[0]);
            password = parts.length > 1 ? decode(parts[1]) : "";
        }
        return new Parsed(jdbc.toString(), username, password);
    }

    private static String ensureSsl(String jdbcUrl) {
        URI uri = URI.create(jdbcUrl.substring("jdbc:".length()));
        if (uri.getHost() == null || !needsSsl(uri.getHost())) {
            return jdbcUrl;
        }
        Map<String, String> query = query(uri.getRawQuery());
        String current = query.get("sslmode");
        String enforced = enforcedSslMode(uri.getHost(), current);
        if (enforced.equals(current)) {
            return jdbcUrl;
        }
        if (current == null) {
            return jdbcUrl + (jdbcUrl.contains("?") ? "&" : "?") + "sslmode=" + enforced;
        }
        return jdbcUrl.replaceFirst("sslmode=[^&]*", "sslmode=" + enforced);
    }

    private static String enforcedSslMode(String host, String current) {
        if (!needsSsl(host)) {
            return current == null || current.isBlank() ? "prefer" : current;
        }
        if (current == null || current.isBlank() || isWeakSslMode(current)) {
            return "require";
        }
        return current;
    }

    private static boolean isWeakSslMode(String mode) {
        String value = mode.toLowerCase();
        return value.equals("disable") || value.equals("allow") || value.equals("prefer");
    }

    private static boolean needsSsl(String host) {
        String value = host.toLowerCase();
        return value.contains(".neon.tech")
                || value.endsWith(".railway.app")
                || value.endsWith(".rlwy.net");
    }

    private static Map<String, String> query(String rawQuery) {
        Map<String, String> values = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return values;
        }
        for (String pair : rawQuery.split("&")) {
            if (pair.isBlank()) {
                continue;
            }
            String[] parts = pair.split("=", 2);
            values.put(decode(parts[0]), parts.length > 1 ? parts[1] : "");
        }
        return values;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
