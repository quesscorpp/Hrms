-- V13: Stage 4 Payroll Safeguards (PAYROLL_FREEZE flag + Async Payroll Jobs queue state)
CREATE TABLE IF NOT EXISTS system_flags (
    id BIGSERIAL PRIMARY KEY,
    flag_key VARCHAR(100) NOT NULL UNIQUE,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    reason VARCHAR(500),
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO system_flags (flag_key, enabled, reason, updated_by)
VALUES ('PAYROLL_FREEZE', FALSE, 'Initial default state', 'SYSTEM')
ON CONFLICT (flag_key) DO NOTHING;

CREATE TABLE IF NOT EXISTS payroll_jobs (
    id BIGSERIAL PRIMARY KEY,
    job_id VARCHAR(64) NOT NULL UNIQUE,
    payroll_month VARCHAR(7) NOT NULL,
    organization_id BIGINT,
    status VARCHAR(30) NOT NULL DEFAULT 'QUEUED',
    total_employees INTEGER NOT NULL DEFAULT 0,
    processed_employees INTEGER NOT NULL DEFAULT 0,
    failed_employees INTEGER NOT NULL DEFAULT 0,
    batch_id BIGINT,
    batch_version INTEGER,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 3,
    triggered_by VARCHAR(255),
    error_message TEXT,
    queued_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at TIMESTAMP,
    completed_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_payroll_jobs_month_status ON payroll_jobs (payroll_month, status);