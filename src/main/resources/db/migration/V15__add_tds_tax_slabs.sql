CREATE TABLE IF NOT EXISTS tds_tax_slabs (
    id BIGSERIAL PRIMARY KEY,
    regime VARCHAR(30) NOT NULL,
    min_annual_income NUMERIC(14, 2) NOT NULL,
    max_annual_income NUMERIC(14, 2),
    tax_rate_percent NUMERIC(5, 2) NOT NULL,
    standard_deduction NUMERIC(12, 2) NOT NULL DEFAULT 75000.00,
    cess_percent NUMERIC(5, 2) NOT NULL DEFAULT 4.00,
    effective_from DATE NOT NULL,
    effective_to DATE
);

CREATE INDEX IF NOT EXISTS idx_tds_tax_slabs_regime_dates
    ON tds_tax_slabs (regime, effective_from, effective_to);