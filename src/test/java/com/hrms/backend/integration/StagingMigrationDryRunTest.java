package com.hrms.backend.integration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

class StagingMigrationDryRunTest {

    @Test
    void migrationsRunCleanlyOnStagingCopyAndPreserveLegacyColumns() throws Exception {
        String stagingUrl = System.getenv("STAGING_CLONE_DB_URL");
        String stagingUser = System.getenv("STAGING_CLONE_DB_USER");
        String stagingPass = System.getenv("STAGING_CLONE_DB_PASSWORD");

        // Runs automatically whenever STAGING_CLONE_DB_URL is configured (local or CI)
        Assumptions.assumeTrue(stagingUrl != null && !stagingUrl.isBlank(),
                "Skipping staging clone migration test because STAGING_CLONE_DB_URL is not set");

        Flyway flyway = Flyway.configure()
                .dataSource(stagingUrl, stagingUser, stagingPass)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .outOfOrder(true)
                .load();

        flyway.validate();
        MigrateResult result = flyway.migrate();
        assertTrue(result.success, "Flyway migration failed on staging copy");

        // Verify backwards compatibility: both legacy (`actor`, `details`) and expanded (`user_id`, `previous_value`, `new_value`) columns coexist
        try (Connection conn = DriverManager.getConnection(stagingUrl, stagingUser, stagingPass);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(
                     "SELECT COUNT(*) FROM information_schema.columns " +
                     "WHERE table_name = 'audit_logs' " +
                     "AND column_name IN ('actor', 'details', 'user_id', 'previous_value', 'new_value')")) {
            assertTrue(rs.next());
            assertEquals(5, rs.getInt(1),
                    "audit_logs must retain legacy columns alongside expanded columns");
        }
    }
}