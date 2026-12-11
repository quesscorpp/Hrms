ALTER TABLE organization_holidays
    ADD COLUMN IF NOT EXISTS occasion VARCHAR(255);