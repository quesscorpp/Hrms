-- V30: Enforce unique department names (HRMS-34 / TC-M05-074)
DO $$
DECLARE
    dup RECORD;
BEGIN
    IF to_regclass('public.departments') IS NOT NULL THEN
        UPDATE departments
        SET name = BTRIM(name)
        WHERE name IS NOT NULL AND name <> BTRIM(name);

        FOR dup IN
            SELECT LOWER(BTRIM(name)) AS norm_name, MIN(id) AS keep_id
            FROM departments
            GROUP BY LOWER(BTRIM(name))
            HAVING COUNT(*) > 1
        LOOP
            IF to_regclass('public.designations') IS NOT NULL THEN
                UPDATE designations
                SET department_id = dup.keep_id
                WHERE department_id IN (
                    SELECT id FROM departments
                    WHERE LOWER(BTRIM(name)) = dup.norm_name
                      AND id <> dup.keep_id
                );
            END IF;

            DELETE FROM departments
            WHERE LOWER(BTRIM(name)) = dup.norm_name
              AND id <> dup.keep_id;
        END LOOP;

        IF NOT EXISTS (
            SELECT 1 FROM pg_constraint
            WHERE conname = 'uq_departments_name'
              AND conrelid = 'departments'::regclass
        ) THEN
            ALTER TABLE departments
                ADD CONSTRAINT uq_departments_name UNIQUE (name);
        END IF;

        EXECUTE 'CREATE UNIQUE INDEX IF NOT EXISTS uq_departments_name_lower ON departments (LOWER(BTRIM(name)))';
    END IF;
END $$;