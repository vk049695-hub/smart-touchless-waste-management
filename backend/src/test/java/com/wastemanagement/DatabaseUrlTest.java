package com.wastemanagement;

import com.wastemanagement.config.DatabaseUrl;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseUrlTest {

    @Test
    void convertsNeonUrlToJdbcWithCredentials() {
        DatabaseUrl.Parsed parsed = DatabaseUrl.parse(
                "postgresql://neondb_owner:s3cret@ep-cool-name-123456.eu-central-1.aws.neon.tech/neondb?sslmode=require");

        assertThat(parsed.jdbcUrl())
                .isEqualTo("jdbc:postgresql://ep-cool-name-123456.eu-central-1.aws.neon.tech/neondb?sslmode=require");
        assertThat(parsed.username()).isEqualTo("neondb_owner");
        assertThat(parsed.password()).isEqualTo("s3cret");
    }

    @Test
    void addsSslModeForNeonWhenMissing() {
        DatabaseUrl.Parsed parsed = DatabaseUrl.parse(
                "postgres://u:p@ep-x-1.eu-central-1.aws.neon.tech/db");
        assertThat(parsed.jdbcUrl()).endsWith("?sslmode=require");
    }

    @Test
    void keepsPortAndDecodesCredentials() {
        DatabaseUrl.Parsed parsed = DatabaseUrl.parse(
                "postgresql://user%40mail.com:p%40ss@db.example.com:5433/mydb");
        assertThat(parsed.jdbcUrl()).isEqualTo("jdbc:postgresql://db.example.com:5433/mydb");
        assertThat(parsed.username()).isEqualTo("user@mail.com");
        assertThat(parsed.password()).isEqualTo("p@ss");
    }

    @Test
    void passesThroughJdbcUrls() {
        DatabaseUrl.Parsed parsed = DatabaseUrl.parse("jdbc:postgresql://localhost:5432/test");
        assertThat(parsed.jdbcUrl()).isEqualTo("jdbc:postgresql://localhost:5432/test");
        assertThat(parsed.username()).isNull();
        assertThat(parsed.password()).isNull();
    }

    @Test
    void rejectsUnknownSchemes() {
        assertThatThrownBy(() -> DatabaseUrl.parse("mysql://host/db"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
