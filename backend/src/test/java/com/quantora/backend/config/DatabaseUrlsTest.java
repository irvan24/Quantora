package com.quantora.backend.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseUrlsTest {

    @Test
    void keepsAnExistingJdbcUrl() {
        DatabaseUrls.Parsed parsed = DatabaseUrls.parse("jdbc:postgresql://127.0.0.1:5433/quantora");
        assertThat(parsed.jdbcUrl()).isEqualTo("jdbc:postgresql://127.0.0.1:5433/quantora");
        assertThat(parsed.username()).isNull();
        assertThat(parsed.password()).isNull();
    }

    @Test
    void convertsANeonUrlAndRequiresSsl() {
        DatabaseUrls.Parsed parsed = DatabaseUrls.parse(
                "postgresql://demo:p%40ss@ep-demo-pooler.eu-central-1.aws.neon.tech/neondb?channel_binding=require"
        );
        assertThat(parsed.jdbcUrl()).isEqualTo(
                "jdbc:postgresql://ep-demo-pooler.eu-central-1.aws.neon.tech:5432/neondb?channel_binding=require&sslmode=require"
        );
        assertThat(parsed.username()).isEqualTo("demo");
        assertThat(parsed.password()).isEqualTo("p@ss");
    }

    @Test
    void addsSslToANeonJdbcUrl() {
        DatabaseUrls.Parsed parsed = DatabaseUrls.parse(
                "jdbc:postgresql://ep-demo.eu-central-1.aws.neon.tech/neondb"
        );
        assertThat(parsed.jdbcUrl()).isEqualTo(
                "jdbc:postgresql://ep-demo.eu-central-1.aws.neon.tech/neondb?sslmode=require"
        );
    }

    @Test
    void rejectsAMissingDatabaseName() {
        assertThatThrownBy(() -> DatabaseUrls.parse("postgres://demo@localhost"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("database name");
    }
}
