CREATE TABLE IF NOT EXISTS employee_salary_overrides (
    id BIGSERIAL PRIMARY KEY,
    employee_id BIGINT NOT NULL,
    component_id BIGINT NOT NULL,
    override_amount DOUBLE PRECISION NOT NULL,
    reason VARCHAR(500) NOT NULL,
    updated_by VARCHAR(150) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_emp_salary_override UNIQUE (employee_id, component_id)
);

CREATE TABLE IF NOT EXISTS salary_override_audit_logs (
    id BIGSERIAL PRIMARY KEY,
    employee_id BIGINT NOT NULL,
    component_id BIGINT NOT NULL,
    component_name VARCHAR(150) NOT NULL,
    old_amount DOUBLE PRECISION NOT NULL,
    new_amount DOUBLE PRECISION NOT NULL,
    reason VARCHAR(500) NOT NULL,
    changed_by VARCHAR(150) NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_salary_override_audit_emp
    ON salary_override_audit_logs (employee_id, changed_at DESC);

ALTER TABLE users ADD COLUMN IF NOT EXISTS organization_id BIGINT;