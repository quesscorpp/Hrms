-- V28: Drop legacy Hibernate-generated unique constraint/index on payroll(employee_id, payroll_month)
-- that blocks versioned payroll batches (v2, v3...) for the same employee and month.
-- Preserves composite uniqueness on (employee_id, payroll_month, batch_id).

ALTER TABLE payroll DROP CONSTRAINT IF EXISTS ukfsghop0aw3elu470qfvolfv20;

DO $$
DECLARE
    rec RECORD;
BEGIN
    -- Drop any unique constraint on payroll covering ONLY (employee_id, payroll_month)
    FOR rec IN
        SELECT c.conname
        FROM pg_constraint c
        WHERE c.conrelid = 'payroll'::regclass
          AND c.contype = 'u'
          AND (
              SELECT array_agg(a.attname::text ORDER BY a.attname)
              FROM unnest(c.conkey) AS k(attnum)
              JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.attnum
          ) = ARRAY['employee_id', 'payroll_month']
    LOOP
        EXECUTE format('ALTER TABLE payroll DROP CONSTRAINT IF EXISTS %I', rec.conname);
    END LOOP;

    -- Drop any standalone unique index on payroll covering ONLY (employee_id, payroll_month)
    FOR rec IN
        SELECT idx_cls.relname AS index_name
        FROM pg_index idx
        JOIN pg_class idx_cls ON idx_cls.oid = idx.indexrelid
        WHERE idx.indrelid = 'payroll'::regclass
          AND idx.indisunique = true
          AND idx.indisprimary = false
          AND NOT EXISTS (SELECT 1 FROM pg_constraint c WHERE c.conindid = idx.indexrelid)
          AND (
              SELECT array_agg(a.attname::text ORDER BY a.attname)
              FROM unnest(idx.indkey) AS k(attnum)
              JOIN pg_attribute a ON a.attrelid = idx.indrelid AND a.attnum = k.attnum
          ) = ARRAY['employee_id', 'payroll_month']
    LOOP
        EXECUTE format('DROP INDEX IF EXISTS %I', rec.index_name);
    END LOOP;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uk_payroll_employee_month_batch
    ON payroll (employee_id, payroll_month, batch_id);