-- V26: Drop any legacy single-column UNIQUE constraint or index on payroll_batches(payroll_month)
-- so re-running payroll for the same month can create version 2, 3, etc.

DO $$
DECLARE
    r RECORD;
BEGIN
    -- 1. Drop any UNIQUE constraint on payroll_batches covering ONLY (payroll_month)
    FOR r IN
        SELECT con.conname
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
        WHERE nsp.nspname = current_schema()
          AND rel.relname = 'payroll_batches'
          AND con.contype = 'u'
          AND array_length(con.conkey, 1) = 1
          AND EXISTS (
              SELECT 1
              FROM pg_attribute att
              WHERE att.attrelid = rel.oid
                AND att.attnum = con.conkey[1]
                AND att.attname = 'payroll_month'
          )
    LOOP
        EXECUTE format('ALTER TABLE payroll_batches DROP CONSTRAINT IF EXISTS %I', r.conname);
    END LOOP;

    -- 2. Drop any standalone single-column UNIQUE index on payroll_batches(payroll_month)
    FOR r IN
        SELECT idx.relname AS index_name
        FROM pg_index i
        JOIN pg_class tbl ON tbl.oid = i.indrelid
        JOIN pg_class idx ON idx.oid = i.indexrelid
        JOIN pg_namespace nsp ON nsp.oid = tbl.relnamespace
        WHERE nsp.nspname = current_schema()
          AND tbl.relname = 'payroll_batches'
          AND i.indisunique = true
          AND i.indisprimary = false
          AND i.indnatts = 1
          AND EXISTS (
              SELECT 1
              FROM pg_attribute att
              WHERE att.attrelid = tbl.oid
                AND att.attnum = i.indkey[0]
                AND att.attname = 'payroll_month'
          )
          AND NOT EXISTS (
              SELECT 1 FROM pg_constraint c WHERE c.conindid = idx.oid
          )
    LOOP
        EXECUTE format('DROP INDEX IF EXISTS %I', r.index_name);
    END LOOP;
END $$;

-- Enforce composite uniqueness on (payroll_month, version)
CREATE UNIQUE INDEX IF NOT EXISTS uq_payroll_batches_month_version
    ON payroll_batches (payroll_month, version);
