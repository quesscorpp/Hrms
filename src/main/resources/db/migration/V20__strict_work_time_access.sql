-- V20: Strict Work Time Access (N-02 Geofence/Wi-Fi, N-03 Breaks/12h Cap, N-04 OT, N-05 Regularization)
-- Expand-only & fully aligned with V19 (Varma V-01).

-- 1. Organization Geofence & Wi-Fi Security Policy (N-02 / S-02)
CREATE TABLE IF NOT EXISTS office_geofence_configs (
    id                      BIGSERIAL PRIMARY KEY,
    organization_id         BIGINT NOT NULL UNIQUE,
    office_name             VARCHAR(150),
    office_latitude         DOUBLE PRECISION,
    office_longitude        DOUBLE PRECISION,
    radius_meters           INTEGER NOT NULL DEFAULT 50,
    allowed_wifi_ssids      TEXT,
    allowed_wifi_bssids     TEXT,
    require_liveness_selfie BOOLEAN NOT NULL DEFAULT TRUE,
    require_device_binding  BOOLEAN NOT NULL DEFAULT TRUE,
    enforce_geofence        BOOLEAN NOT NULL DEFAULT TRUE,
    enforce_wifi            BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by              VARCHAR(150),
    created_at              TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. Employee Bound Device ID (N-02)
ALTER TABLE employees ADD COLUMN IF NOT EXISTS registered_device_id VARCHAR(255);

-- 3. Expand Attendance with net-new columns beyond V19 (V19 already adds latitude, longitude, wifi_ssid, device_id, break_start TIME, break_end TIME, is_regularized)
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS wifi_bssid VARCHAR(100);
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS liveness_selfie_url TEXT;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS liveness_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS total_break_minutes INTEGER NOT NULL DEFAULT 0;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS auto_break_deducted BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS comp_off_hours NUMERIC(5, 2) NOT NULL DEFAULT 0.00;

-- 4. Detailed Break Sessions Log (N-03 / T-03)
CREATE TABLE IF NOT EXISTS attendance_breaks (
    id                  BIGSERIAL PRIMARY KEY,
    attendance_id       BIGINT NOT NULL,
    employee_id         BIGINT NOT NULL,
    organization_id     BIGINT,
    break_start         TIMESTAMP NOT NULL,
    break_end           TIMESTAMP,
    duration_minutes    INTEGER,
    created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_att_breaks_attendance ON attendance_breaks (attendance_id);
CREATE INDEX IF NOT EXISTS idx_att_breaks_employee ON attendance_breaks (employee_id);

-- 5. Expand V19 ot_requests with org, approved_hours, and review_comment (N-04 / S-04 / T-04)
ALTER TABLE ot_requests ADD COLUMN IF NOT EXISTS organization_id BIGINT;
ALTER TABLE ot_requests ADD COLUMN IF NOT EXISTS approved_hours NUMERIC(5, 2);
ALTER TABLE ot_requests ADD COLUMN IF NOT EXISTS review_comment TEXT;
CREATE INDEX IF NOT EXISTS idx_ot_requests_org_status ON ot_requests (organization_id, status);

-- 6. Missed Punch / Time Regularization Requests (N-05 / S-04 / T-04)
CREATE TABLE IF NOT EXISTS time_regularization_requests (
    id                      BIGSERIAL PRIMARY KEY,
    organization_id         BIGINT,
    employee_id             BIGINT NOT NULL,
    attendance_date         DATE NOT NULL,
    missed_type             VARCHAR(20) NOT NULL DEFAULT 'CHECK_IN',
    requested_time          TIME,
    original_check_in       TIME,
    original_check_out      TIME,
    requested_check_in      TIME,
    requested_check_out     TIME,
    reason                  TEXT NOT NULL,
    proof_url               TEXT,
    status                  VARCHAR(30) NOT NULL DEFAULT 'PENDING_MANAGER',
    manager_reviewed_by     VARCHAR(150),
    manager_reviewed_at     TIMESTAMP,
    manager_comment         TEXT,
    hr_regularized_by       VARCHAR(150),
    hr_regularized_at       TIMESTAMP,
    hr_comment              TEXT,
    created_at              TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_time_reg_emp_date ON time_regularization_requests (employee_id, attendance_date);
CREATE INDEX IF NOT EXISTS idx_time_reg_org_status ON time_regularization_requests (organization_id, status);