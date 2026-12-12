-- ============================================================================
-- V18: Expand-Phase Migration for Audit Trail (Task V-8.1 / V-9.1)
-- Rule: EXPAND ONLY — never DROP or RENAME columns in the same release.
-- Existing columns remain intact for backwards compatibility and rollback safety.
-- ============================================================================

ALTER TABLE audit_logs
    ADD COLUMN IF NOT EXISTS user_id VARCHAR(255),
    ADD COLUMN IF NOT EXISTS previous_value TEXT,
    ADD COLUMN IF NOT EXISTS new_value TEXT;

-- Conditionally backfill `user_id` only if a legacy actor column exists on this environment
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'audit_logs'
          AND column_name = 'actor'
    ) THEN
        EXECUTE 'UPDATE audit_logs SET user_id = actor WHERE user_id IS NULL AND actor IS NOT NULL';
    ELSIF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'audit_logs'
          AND column_name = 'performed_by'
    ) THEN
        EXECUTE 'UPDATE audit_logs SET user_id = performed_by WHERE user_id IS NULL AND performed_by IS NOT NULL';
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_audit_logs_user_id ON audit_logs (user_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_entity_lookup ON audit_logs (entity_type, entity_id);