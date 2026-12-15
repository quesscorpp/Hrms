-- V22: Sync missing entity columns for Hibernate ddl-auto=validate & add Task V-07 payroll composite index
-- Expand-only and idempotent (IF NOT EXISTS), compatible with PostgreSQL 12.22+

ALTER TABLE IF EXISTS attendance
    ADD COLUMN IF NOT EXISTS late_minutes BIGINT DEFAULT 0;

CREATE INDEX IF NOT EXISTS idx_payroll_emp_payroll_month ON payroll (employee_id, payroll_month);
