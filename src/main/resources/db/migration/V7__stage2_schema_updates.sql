-- 1. Shifts grace period (guarded for brand-new empty DBs where Hibernate creates tables after Flyway)
DO $$
BEGIN
    IF to_regclass('public.shifts') IS NOT NULL THEN
        EXECUTE 'ALTER TABLE shifts ADD COLUMN IF NOT EXISTS grace_period_minutes INTEGER NOT NULL DEFAULT 0';
    END IF;
END $$;

-- 2. Missing Employee fields for S-37, S-38, T-42
DO $$
BEGIN
    IF to_regclass('public.employees') IS NOT NULL THEN
        EXECUTE $ddl$
            ALTER TABLE employees
                ADD COLUMN IF NOT EXISTS account_holder_name VARCHAR(255),
                ADD COLUMN IF NOT EXISTS reporting_manager VARCHAR(255),
                ADD COLUMN IF NOT EXISTS emergency_contact_relation VARCHAR(100),
                ADD COLUMN IF NOT EXISTS aadhaar_number VARCHAR(20)
        $ddl$;
    END IF;
END $$;

-- 3. Server-side EMP### code sequence (always created) + setval & unique index (guarded)
CREATE SEQUENCE IF NOT EXISTS employee_code_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

DO $$
BEGIN
    IF to_regclass('public.employees') IS NOT NULL THEN
        EXECUTE $ddl$
            SELECT setval(
                'employee_code_seq',
                GREATEST(
                    COALESCE(
                        (SELECT MAX(CAST(SUBSTRING(employee_code FROM 4) AS BIGINT))
                         FROM employees
                         WHERE employee_code ~ '^EMP[0-9]+$'),
                        0
                    ),
                    1
                ),
                EXISTS (SELECT 1 FROM employees WHERE employee_code ~ '^EMP[0-9]+$')
            )
        $ddl$;
        EXECUTE 'CREATE UNIQUE INDEX IF NOT EXISTS uk_employees_employee_code ON employees (employee_code)';
    END IF;
END $$;

-- 4. Leave policy fields for S-41
DO $$
BEGIN
    IF to_regclass('public.leave_policies') IS NOT NULL THEN
        EXECUTE $ddl$
            ALTER TABLE leave_policies
                ADD COLUMN IF NOT EXISTS code VARCHAR(20),
                ADD COLUMN IF NOT EXISTS max_carry_forward_days INTEGER NOT NULL DEFAULT 0,
                ADD COLUMN IF NOT EXISTS requires_attachment BOOLEAN NOT NULL DEFAULT FALSE,
                ADD COLUMN IF NOT EXISTS paid BOOLEAN NOT NULL DEFAULT TRUE
        $ddl$;
    END IF;
END $$;

-- 5. Holiday type column for T-44 / V-44
DO $$
BEGIN
    IF to_regclass('public.organization_holidays') IS NOT NULL THEN
        EXECUTE $ddl$
            ALTER TABLE organization_holidays
                ADD COLUMN IF NOT EXISTS holiday_type VARCHAR(50) NOT NULL DEFAULT 'COMPANY'
        $ddl$;
    END IF;
END $$;

-- 6. N-44 Attendance indexes
DO $$
BEGIN
    IF to_regclass('public.attendance') IS NOT NULL THEN
        EXECUTE 'CREATE INDEX IF NOT EXISTS idx_attendance_emp_date ON attendance (employee_id, attendance_date)';
    END IF;
    IF to_regclass('public.attendance_logs') IS NOT NULL THEN
        EXECUTE 'CREATE INDEX IF NOT EXISTS idx_attendance_logs_emp_date ON attendance_logs (employee_id, attendance_date)';
    END IF;
END $$;