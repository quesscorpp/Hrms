package com.hrms.backend.integration;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpandContractMigrationValidatorTest {

    private static final Path MIGRATION_DIR = Paths.get("src/main/resources/db/migration");
    private static final int ENFORCEMENT_START_VERSION = 18;

    // Disallowed destructive operations during Expand releases
    private static final Pattern DESTRUCTIVE_DDL = Pattern.compile(
            "(?i)\\b(DROP\\s+COLUMN|RENAME\\s+COLUMN|RENAME\\s+TO|DROP\\s+TABLE|TRUNCATE\\s+TABLE)\\b"
    );

    private static final Pattern VERSION_PREFIX = Pattern.compile("^V(\\d+)__.*\\.sql$");

    @Test
    void enforceExpandThenContractOnMigrations() throws IOException {
        if (!Files.exists(MIGRATION_DIR)) {
            return;
        }

        List<String> violations = new ArrayList<>();

        try (Stream<Path> paths = Files.list(MIGRATION_DIR)) {
            List<Path> migrationFiles = paths
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();

            for (Path file : migrationFiles) {
                String filename = file.getFileName().toString();
                Matcher versionMatcher = VERSION_PREFIX.matcher(filename);
                if (!versionMatcher.matches()) {
                    continue;
                }

                int version = Integer.parseInt(versionMatcher.group(1));
                if (version < ENFORCEMENT_START_VERSION) {
                    continue;
                }

                String content = Files.readString(file);
                if (content.contains("-- CONTRACT-PHASE-APPROVED:")) {
                    continue;
                }

                // Strip single-line SQL comments before scanning DDL
                String strippedSql = content.replaceAll("(?m)^\\s*--.*$", "");
                Matcher ddlMatcher = DESTRUCTIVE_DDL.matcher(strippedSql);
                while (ddlMatcher.find()) {
                    violations.add(filename + " contains forbidden destructive DDL '"
                            + ddlMatcher.group(1) + "' without '-- CONTRACT-PHASE-APPROVED: <ticket>'");
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "Expand-then-Contract policy violated:\n - " + String.join("\n - ", violations));
    }
}