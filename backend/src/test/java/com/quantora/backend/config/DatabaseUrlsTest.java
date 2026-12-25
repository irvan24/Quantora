package com.quantora.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.support.SpringFactoriesLoader;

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
    void upgradesAWeakNeonSslMode() {
        DatabaseUrls.Parsed uri = DatabaseUrls.parse(
                "postgresql://demo:secret@ep-demo.eu-central-1.aws.neon.tech/neondb?sslmode=disable"
        );
        assertThat(uri.jdbcUrl()).isEqualTo(
                "jdbc:postgresql://ep-demo.eu-central-1.aws.neon.tech:5432/neondb?sslmode=require"
        );
        DatabaseUrls.Parsed jdbc = DatabaseUrls.parse(
                "jdbc:postgresql://ep-demo.eu-central-1.aws.neon.tech/neondb?sslmode=prefer"
        );
        assertThat(jdbc.jdbcUrl()).isEqualTo(
                "jdbc:postgresql://ep-demo.eu-central-1.aws.neon.tech/neondb?sslmode=require"
        );
    }

    @Test
    void registersTheBoot4ProcessorAndMapsANeonDatabaseUrl() {
        assertThat(SpringFactoriesLoader.loadFactoryNames(
                org.springframework.boot.EnvironmentPostProcessor.class,
                DatabaseUrlsTest.class.getClassLoader()))
                .contains(DatabaseUrlEnvironmentPostProcessor.class.getName());

        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource(
                "neon", java.util.Map.of(
                        "DATABASE_URL",
                        "postgresql://demo:secret@ep-demo.eu-central-1.aws.neon.tech/neondb?sslmode=require")));
        new DatabaseUrlEnvironmentPostProcessor().postProcessEnvironment(environment, new SpringApplication());
        assertThat(environment.getProperty("DB_URL"))
                .isEqualTo("jdbc:postgresql://ep-demo.eu-central-1.aws.neon.tech:5432/neondb?sslmode=require");
        assertThat(environment.getProperty("DB_USERNAME")).isEqualTo("demo");
        assertThat(environment.getProperty("spring.datasource.url"))
                .isEqualTo(environment.getProperty("DB_URL"));
    }

    @Test
    void leavesTheH2TestDatasourceAloneWhenANeonUrlIsPresent() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource(
                "mixed", java.util.Map.of(
                        "spring.datasource.url", "jdbc:h2:mem:quantora",
                        "DATABASE_URL",
                        "postgresql://demo:secret@ep-demo.eu-central-1.aws.neon.tech/neondb?sslmode=require")));
        new DatabaseUrlEnvironmentPostProcessor().postProcessEnvironment(environment, new SpringApplication());
        assertThat(environment.getProperty("spring.datasource.url")).isEqualTo("jdbc:h2:mem:quantora");
        assertThat(environment.getProperty("DB_URL")).isNull();
    }

    @Test
    void mapsANeonUrlWhenTheDatasourceStillPointsAtTheDbUrlPlaceholder() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource(
                "placeholders", java.util.Map.of(
                        "spring.datasource.url", "${DB_URL}",
                        "DATABASE_URL",
                        "postgresql://demo:secret@ep-demo.eu-central-1.aws.neon.tech/neondb?sslmode=require")));
        new DatabaseUrlEnvironmentPostProcessor().postProcessEnvironment(environment, new SpringApplication());
        assertThat(environment.getProperty("DB_URL"))
                .isEqualTo("jdbc:postgresql://ep-demo.eu-central-1.aws.neon.tech:5432/neondb?sslmode=require");
    }

    @Test
    void rejectsAMissingDatabaseName() {
        assertThatThrownBy(() -> DatabaseUrls.parse("postgres://demo@localhost"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("database name");
    }
}
