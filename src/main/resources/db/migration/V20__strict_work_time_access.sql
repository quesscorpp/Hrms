-- V20: Strict Work Time Access (N-02 Geofence/Wi-Fi, N-03 Breaks/12h Cap, N-04 OT, N-05 Regularization)
-- Expand-only & idempotent with V19 (Varma V-01).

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

ALTER TABLE employees ADD COLUMN IF NOT EXISTS registered_device_id VARCHAR(255);

ALTER TABLE attendance ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS wifi_ssid VARCHAR(150);
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS wifi_bssid VARCHAR(100);
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS device_id VARCHAR(255);
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS liveness_selfie_url TEXT;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS liveness_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS break_start TIMESTAMP;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS break_end TIMESTAMP;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS total_break_minutes INTEGER NOT NULL DEFAULT 0;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS auto_break_deducted BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS is_regularized BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS comp_off_hours NUMERIC(5, 2) NOT NULL DEFAULT 0.00;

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

CREATE TABLE IF NOT EXISTS ot_requests (
    id                  BIGSERIAL PRIMARY KEY,
    organization_id     BIGINT,
    employee_id         BIGINT NOT NULL,
    ot_date             DATE NOT NULL,
    requested_hours     NUMERIC(5, 2) NOT NULL,
    approved_hours      NUMERIC(5, 2),
    reason              TEXT NOT NULL,
    status              VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    reviewed_by         VARCHAR(150),
    reviewed_at         TIMESTAMP,
    review_comment      TEXT,
    created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_ot_requests_emp_date ON ot_requests (employee_id, ot_date);
CREATE INDEX IF NOT EXISTS idx_ot_requests_org_status ON ot_requests (organization_id, status);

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