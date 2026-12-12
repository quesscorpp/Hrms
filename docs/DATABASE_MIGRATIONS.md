\# Database Backwards-Compatible Migrations (Expand then Contract)



All schema changes in `com.hrms.backend` follow the \*\*Expand → Migrate → Contract\*\* pattern so zero-downtime deployments and instant rollbacks remain safe.



\## 1. Expand Phase (Release N)

\- Add new nullable columns (`ADD COLUMN IF NOT EXISTS ...`), new tables, or new indexes.

\- Dual-write in application code to both old and new columns (`actor` and `user\_id`).

\- \*\*Forbidden in Release N:\*\* `DROP COLUMN`, `RENAME COLUMN`, `DROP TABLE`, or adding `NOT NULL` without a default value.



\## 2. Backfill \& Verification Phase (Release N / N+1)

\- Backfill historical rows in batches or idempotent `UPDATE ... WHERE new\_col IS NULL`.

\- Verify application reads from the new column with fallback to the legacy column.



\## 3. Contract Phase (Release N+1 or later)

\- Only after Release N is deployed and no active code or rollback target reads the old column:

&#x20; - Drop the legacy column in a dedicated Flyway migration.

&#x20; - Document the release boundary at the top of the SQL file using:

&#x20;   `-- CONTRACT-PHASE-APPROVED: <JIRA-ID> (legacy column unused since Release N)`



\## Staging Copy Verification Procedure

1\. Create an instant copy-on-write branch of staging in Neon (`neon branches create --parent staging --name migration-dry-run`).

2\. Run Flyway against the branch:

&#x20;  ```bash

&#x20;  STAGING\_CLONE\_DB\_URL="jdbc:postgresql://<branch-host>/neondb?sslmode=require" \\

&#x20;  STAGING\_CLONE\_DB\_USER="<user>" \\

&#x20;  STAGING\_CLONE\_DB\_PASSWORD="<pass>" \\

&#x20;  ./mvnw test -Dtest=ExpandContractMigrationValidatorTest,StagingMigrationDryRunTest

&#x20;  ```

3\. Delete the temporary Neon branch once verified.

