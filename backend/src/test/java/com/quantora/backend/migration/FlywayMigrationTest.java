package com.quantora.backend.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs every Flyway migration on an empty PostgreSQL (the version docker-compose uses), then
 * starts the application with {@code ddl-auto: validate}, as production does. A migration that
 * fails, or that no longer matches the JPA entities, fails this test and therefore CI.
 * Requires Docker, like local development (see CLAUDE.md for Colima). Skip it locally with
 * {@code -DexcludedGroups=postgres}; CI always runs it.
 */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.flyway.connect-retries=10"
})
@ActiveProfiles("test")
@Testcontainers
@Tag("postgres")
class FlywayMigrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    @Autowired
    private Flyway flyway;

    @Test
    void everyMigrationAppliesFromScratchAndMatchesTheEntities() {
        MigrationInfo[] applied = flyway.info().applied();

        assertThat(flyway.info().pending()).isEmpty();
        assertThat(applied).isNotEmpty();
        assertThat(Arrays.stream(applied).allMatch(info -> info.getState().isApplied() && !info.getState().isFailed())).isTrue();
        assertThat(flyway.info().current().getVersion().getVersion())
                .isEqualTo(Arrays.stream(flyway.info().all()).reduce((first, last) -> last).orElseThrow().getVersion().getVersion());
    }
}
