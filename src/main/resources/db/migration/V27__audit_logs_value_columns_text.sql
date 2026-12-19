-- V27: Widen audit_logs.previous_value and new_value from VARCHAR(500) (V9) to TEXT.
-- V18 used ADD COLUMN IF NOT EXISTS which was a no-op on existing columns.
-- Widening VARCHAR -> TEXT in PostgreSQL is metadata-only and non-destructive.

ALTER TABLE audit_logs
    ALTER COLUMN previous_value TYPE TEXT,
    ALTER COLUMN new_value TYPE TEXT;