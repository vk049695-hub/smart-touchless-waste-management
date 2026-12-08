package com.wastemanagement.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * Converts the connection string formats commonly handed out by cloud
 * PostgreSQL providers (e.g. Neon: postgresql://user:pass@host/db?sslmode=require)
 * into a JDBC URL plus credentials.
 */
public final class DatabaseUrl {

    public record Parsed(String jdbcUrl, String username, String password) {
    }

    private DatabaseUrl() {
    }

    public static Parsed parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Database URL must not be blank");
        }
        String value = raw.trim();

        if (value.startsWith("jdbc:postgresql://")) {
            return new Parsed(value, null, null);
        }
        if (!value.startsWith("postgres://") && !value.startsWith("postgresql://")) {
            throw new IllegalArgumentException(
                    "Unsupported database URL scheme; expected postgres://, postgresql:// or jdbc:postgresql://");
        }

        URI uri = URI.create(value.replaceFirst("^postgres(ql)?://", "http://"));

        String user = null;
        String password = null;
        String userInfo = uri.getUserInfo();
        if (userInfo != null && !userInfo.isBlank()) {
            int sep = userInfo.indexOf(':');
            if (sep >= 0) {
                user = decode(userInfo.substring(0, sep));
                password = decode(userInfo.substring(sep + 1));
            } else {
                user = decode(userInfo);
            }
        }

        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("Database URL is missing a host");
        }

        StringBuilder jdbc = new StringBuilder("jdbc:postgresql://").append(uri.getHost());
        if (uri.getPort() > 0) {
            jdbc.append(':').append(uri.getPort());
        }
        String path = uri.getPath();
        jdbc.append(path != null && !path.isBlank() ? path : "/");

        String query = uri.getQuery();
        boolean isNeon = uri.getHost().endsWith(".neon.tech");
        if (query != null && !query.isBlank()) {
            jdbc.append('?').append(query);
            if (isNeon && !query.contains("sslmode")) {
                jdbc.append("&sslmode=require");
            }
        } else if (isNeon) {
            jdbc.append("?sslmode=require");
        }

        return new Parsed(jdbc.toString(), user, password);
    }

    private static String decode(String part) {
        return URLDecoder.decode(part, StandardCharsets.UTF_8);
    }
}
