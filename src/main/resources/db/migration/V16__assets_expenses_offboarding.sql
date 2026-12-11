-- V16: Stages 5-7 Core Modules (N-5.1 Assets, N-5.2 Expenses, N-5.3 Offboarding)
CREATE TABLE IF NOT EXISTS assets (
    id BIGSERIAL PRIMARY KEY,
    organization_id BIGINT,
    asset_tag VARCHAR(80) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    category VARCHAR(50) NOT NULL,
    serial_number VARCHAR(120),
    model VARCHAR(150),
    status VARCHAR(30) NOT NULL DEFAULT 'AVAILABLE',
    condition_status VARCHAR(30) NOT NULL DEFAULT 'GOOD',
    assigned_employee_id BIGINT,
    assigned_at TIMESTAMP,
    handover_notes TEXT,
    returned_at TIMESTAMP,
    return_condition VARCHAR(30),
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_assets_assigned_emp_status ON assets (assigned_employee_id, status);
CREATE INDEX IF NOT EXISTS idx_assets_org_status ON assets (organization_id, status);

CREATE TABLE IF NOT EXISTS asset_history (
    id BIGSERIAL PRIMARY KEY,
    asset_id BIGINT NOT NULL REFERENCES assets(id) ON DELETE CASCADE,
    employee_id BIGINT,
    action VARCHAR(40) NOT NULL,
    condition_status VARCHAR(30),
    notes TEXT,
    performed_by VARCHAR(255),
    performed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_asset_history_asset ON asset_history (asset_id, performed_at DESC);

CREATE TABLE IF NOT EXISTS expense_claims (
    id BIGSERIAL PRIMARY KEY,
    organization_id BIGINT,
    employee_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    category VARCHAR(60) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'INR',
    expense_date DATE NOT NULL,
    description TEXT,
    receipt_url TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    manager_approved_by VARCHAR(255),
    manager_approved_at TIMESTAMP,
    finance_approved_by VARCHAR(255),
    finance_approved_at TIMESTAMP,
    paid_by VARCHAR(255),
    paid_at TIMESTAMP,
    payment_reference VARCHAR(120),
    rejection_reason TEXT,
    rejected_by VARCHAR(255),
    rejected_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_expense_claims_emp_status ON expense_claims (employee_id, status);
CREATE INDEX IF NOT EXISTS idx_expense_claims_status ON expense_claims (status, created_at DESC);

CREATE TABLE IF NOT EXISTS offboarding_requests (
    id BIGSERIAL PRIMARY KEY,
    organization_id BIGINT,
    employee_id BIGINT NOT NULL,
    resignation_date DATE NOT NULL,
    last_working_day DATE NOT NULL,
    reason TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'INITIATED',
    it_clearance_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    it_cleared_by VARCHAR(255),
    it_cleared_at TIMESTAMP,
    it_notes TEXT,
    finance_clearance_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    finance_cleared_by VARCHAR(255),
    finance_cleared_at TIMESTAMP,
    finance_notes TEXT,
    manager_clearance_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    manager_cleared_by VARCHAR(255),
    manager_cleared_at TIMESTAMP,
    manager_notes TEXT,
    handover_notes TEXT,
    handover_submitted_at TIMESTAMP,
    fnf_settled BOOLEAN NOT NULL DEFAULT FALSE,
    fnf_settled_by VARCHAR(255),
    fnf_settled_at TIMESTAMP,
    fnf_amount NUMERIC(12, 2),
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_offboarding_emp_status ON offboarding_requests (employee_id, status);