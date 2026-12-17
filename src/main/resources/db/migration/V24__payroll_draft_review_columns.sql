-- V24: Per-employee payroll draft review columns

ALTER TABLE payroll
    ADD COLUMN IF NOT EXISTS review_status VARCHAR(32);

ALTER TABLE payroll
    ADD COLUMN IF NOT EXISTS review_reason VARCHAR(500);

ALTER TABLE payroll
    ADD COLUMN IF NOT EXISTS reviewed_by VARCHAR(255);

ALTER TABLE payroll
    ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP;