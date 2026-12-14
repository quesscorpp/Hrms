-- V12: Add active flag to users table to support soft deactivation (INACTIVE / TERMINATED employees)
ALTER TABLE users ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;