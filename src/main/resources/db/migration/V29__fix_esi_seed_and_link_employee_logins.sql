-- V29 (HRMS-22):
-- 1. Update seeded statutory_config ESI rate from 0.75% to 1.75%.
-- 2. Backfill missing employees rows for existing EMPLOYEE / MANAGER logins so ESS access is unblocked.

UPDATE statutory_config
SET esi_percent = 1.75
WHERE esi_percent = 0.75;

INSERT INTO employees (
    organization_id,
    employee_code,
    first_name,
    last_name,
    email,
    status,
    created_at,
    updated_at
)
SELECT
    COALESCE(u.organization_id, (SELECT o.id FROM organizations o ORDER BY o.id ASC LIMIT 1)) AS organization_id,
    'EMP-LNK-' || u.id AS employee_code,
    COALESCE(
        NULLIF(split_part(TRIM(COALESCE(u.full_name, '')), ' ', 1), ''),
        NULLIF(split_part(TRIM(u.email), '@', 1), ''),
        'Employee'
    ) AS first_name,
    CASE
        WHEN position(' ' IN TRIM(COALESCE(u.full_name, ''))) > 0
            THEN COALESCE(NULLIF(TRIM(substring(TRIM(u.full_name) FROM position(' ' IN TRIM(u.full_name)) + 1)), ''), 'Employee')
        ELSE 'Employee'
    END AS last_name,
    LOWER(TRIM(u.email)) AS email,
    'ACTIVE' AS status,
    NOW() AS created_at,
    NOW() AS updated_at
FROM users u
JOIN roles r ON r.id = u.role_id
WHERE UPPER(r.name) IN ('EMPLOYEE', 'MANAGER')
  AND u.email IS NOT NULL
  AND TRIM(u.email) <> ''
  AND COALESCE(u.organization_id, (SELECT o.id FROM organizations o ORDER BY o.id ASC LIMIT 1)) IS NOT NULL
  AND NOT EXISTS (
      SELECT 1
      FROM employees e
      WHERE LOWER(TRIM(e.email)) = LOWER(TRIM(u.email))
  );