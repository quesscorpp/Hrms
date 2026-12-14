-- ============================================================================
-- V19: Expand-Phase Migration for Attendance Geofence/Break Fields & OT Requests (Task V-01)
-- Rule: EXPAND ONLY — never DROP or RENAME columns in the same release.
-- All new columns are nullable or defaulted for backwards compatibility.
-- ============================================================================

-- 1. Expand `attendance` table with location, device, break, and regularization fields
ALTER TABLE attendance
    ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS wifi_ssid VARCHAR(128),
    ADD COLUMN IF NOT EXISTS device_id VARCHAR(128),
    ADD COLUMN IF NOT EXISTS break_start TIME,
    ADD COLUMN IF NOT EXISTS break_end TIME,
    ADD COLUMN IF NOT EXISTS is_regularized BOOLEAN DEFAULT FALSE;

-- Backfill NULL `is_regularized` rows safely without locking
UPDATE attendance SET is_regularized = FALSE WHERE is_regularized IS NULL;

-- Expand `attendance_logs` or `attendance_regularizations` if present in this environment
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.tables
        WHERE table_schema = 'public'
          AND table_name = 'attendance_logs'
    ) THEN
        EXECUTE 'ALTER TABLE attendance_logs
            ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION,
            ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION,
            ADD COLUMN IF NOT EXISTS wifi_ssid VARCHAR(128),
            ADD COLUMN IF NOT EXISTS device_id VARCHAR(128),
            ADD COLUMN IF NOT EXISTS break_start TIME,
            ADD COLUMN IF NOT EXISTS break_end TIME,
            ADD COLUMN IF NOT EXISTS is_regularized BOOLEAN DEFAULT FALSE';
    END IF;
END $$;

-- 2. Create `ot_requests` table for Overtime tracking & payroll integration
CREATE TABLE IF NOT EXISTS ot_requests (
    id BIGSERIAL PRIMARY KEY,
    employee_id BIGINT NOT NULL,
    attendance_id BIGINT,
    ot_date DATE NOT NULL,
    ot_hours NUMERIC(5, 2) NOT NULL,
    reason VARCHAR(500),
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    approved_by VARCHAR(255),
    approved_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    CONSTRAINT fk_ot_requests_employee FOREIGN KEY (employee_id) REFERENCES employees (id),
    CONSTRAINT fk_ot_requests_attendance FOREIGN KEY (attendance_id) REFERENCES attendance (id)
);

CREATE INDEX IF NOT EXISTS idx_ot_requests_employee_date ON ot_requests (employee_id, ot_date);
CREATE INDEX IF NOT EXISTS idx_ot_requests_status ON ot_requests (status);