package com.placementpilot.backend;

import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.flywaydb.core.api.output.MigrateResult;
import org.flywaydb.core.api.output.ValidateResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Connection;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies database connection pooling, Flyway migration execution/validation,
 * idempotent re-execution, and Actuator DB health in the isolated test profile.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class DatabaseFoundationTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Flyway flyway;

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void hikariDataSourceIsConfiguredAndValid() throws Exception {
        assertThat(dataSource).isInstanceOf(HikariDataSource.class);
        HikariDataSource hikari = (HikariDataSource) dataSource;
        assertThat(hikari.getPoolName()).isEqualTo("PlacementPilotHikariPool");
        assertThat(hikari.getJdbcUrl()).startsWith("jdbc:h2:mem:placementpilot_test");

        try (Connection connection = dataSource.getConnection()) {
            assertThat(connection.isValid(2)).isTrue();
        }
    }

    @Test
    void flywayAppliesBaselineAndValidatesWithoutBaselines() {
        assertThat(flyway.getConfiguration().isBaselineOnMigrate()).isFalse();
        assertThat(flyway.getConfiguration().isValidateOnMigrate()).isTrue();
        assertThat(flyway.getConfiguration().isOutOfOrder()).isFalse();
        assertThat(flyway.getConfiguration().isCleanDisabled()).isTrue();

        MigrationInfo[] applied = flyway.info().applied();
        assertThat(applied).hasSize(24);
        assertThat(applied[0].getVersion().getVersion()).isEqualTo("1");
        assertThat(applied[0].getScript()).isEqualTo("V1__init_baseline.sql");
        assertThat(applied[0].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[13].getVersion().getVersion()).isEqualTo("15");
        assertThat(applied[13].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[14].getVersion().getVersion()).isEqualTo("16");
        assertThat(applied[14].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[15].getVersion().getVersion()).isEqualTo("17");
        assertThat(applied[15].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[16].getVersion().getVersion()).isEqualTo("18");
        assertThat(applied[16].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[17].getVersion().getVersion()).isEqualTo("19");
        assertThat(applied[17].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[18].getVersion().getVersion()).isEqualTo("20");
        assertThat(applied[18].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[19].getVersion().getVersion()).isEqualTo("21");
        assertThat(applied[19].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[20].getVersion().getVersion()).isEqualTo("22");
        assertThat(applied[20].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[21].getVersion().getVersion()).isEqualTo("23");
        assertThat(applied[21].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[22].getVersion().getVersion()).isEqualTo("24");
        assertThat(applied[22].getState()).isEqualTo(MigrationState.SUCCESS);
        assertThat(applied[23].getVersion().getVersion()).isEqualTo("25");
        assertThat(applied[23].getState()).isEqualTo(MigrationState.SUCCESS);

        ValidateResult validateResult = flyway.validateWithResult();
        assertThat(validateResult.validationSuccessful).isTrue();
    }

    @Test
    void repeatedFlywayMigrateDoesNotDuplicateMigrations() {
        MigrateResult secondRun = flyway.migrate();
        assertThat(secondRun.migrationsExecuted).isZero();
        assertThat(flyway.info().applied()).hasSize(24);
    }

    @Test
    void actuatorHealthIncludesDatabaseComponentUp() {
        ResponseEntity<String> response = restTemplate.getForEntity("/actuator/health", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"status\":\"UP\"");
        assertThat(response.getBody()).contains("\"db\":{\"status\":\"UP\"");
    }
}
