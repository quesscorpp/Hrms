-- V17: Stages 8-9 (N-9.1 DPDP Retention Policies + N-9.2 Per-Org Feature Flags)
CREATE TABLE IF NOT EXISTS organization_feature_flags (
    id BIGSERIAL PRIMARY KEY,
    organization_id BIGINT NOT NULL,
    flag_key VARCHAR(80) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    description VARCHAR(500),
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_org_feature_flag UNIQUE (organization_id, flag_key)
);

CREATE INDEX IF NOT EXISTS idx_org_feature_flags_org ON organization_feature_flags (organization_id);

CREATE TABLE IF NOT EXISTS data_retention_policies (
    id BIGSERIAL PRIMARY KEY,
    organization_id BIGINT NOT NULL,
    data_category VARCHAR(60) NOT NULL,
    s3_prefix VARCHAR(120) NOT NULL,
    retention_days INTEGER NOT NULL DEFAULT 2555,
    auto_purge_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    last_applied_at TIMESTAMP,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_org_retention_category UNIQUE (organization_id, data_category)
);

CREATE INDEX IF NOT EXISTS idx_retention_policies_org ON data_retention_policies (organization_id);