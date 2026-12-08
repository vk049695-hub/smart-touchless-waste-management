package com.wastemanagement.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import javax.sql.DataSource;

/**
 * Builds the DataSource. If DATABASE_URL is present (as provided by Neon and
 * Render) it wins; otherwise the regular spring.datasource.* properties are
 * used, which keeps local development and the "local" H2 profile working.
 */
@Configuration
public class DataSourceConfig {

    @Bean
    @Primary
    public DataSource dataSource(DataSourceProperties properties) {
        String databaseUrl = System.getenv("DATABASE_URL");

        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName("waste-pool");
        dataSource.setMaximumPoolSize(5);
        dataSource.setMinimumIdle(1);
        dataSource.setConnectionTimeout(10_000);

        if (databaseUrl != null && !databaseUrl.isBlank()) {
            DatabaseUrl.Parsed parsed = DatabaseUrl.parse(databaseUrl);
            dataSource.setJdbcUrl(parsed.jdbcUrl());

            String user = envOrNull("DB_USERNAME");
            String password = envOrNull("DB_PASSWORD");
            dataSource.setUsername(user != null ? user : parsed.username());
            dataSource.setPassword(password != null ? password : parsed.password());
        } else {
            dataSource.setJdbcUrl(properties.getUrl());
            dataSource.setUsername(properties.getUsername());
            dataSource.setPassword(properties.getPassword());
            if (properties.getDriverClassName() != null && !properties.getDriverClassName().isBlank()) {
                dataSource.setDriverClassName(properties.getDriverClassName());
            }
        }
        return dataSource;
    }

    private static String envOrNull(String name) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? null : value;
    }
}
