-- Task V-07: Composite indexes on employee_id, month/date, and year/status for fast payroll & attendance queries
CREATE INDEX IF NOT EXISTS idx_payroll_employee_month
    ON payroll (employee_id, payroll_month);

CREATE INDEX IF NOT EXISTS idx_payroll_month_batch_status
    ON payroll (payroll_month, batch_id, status);

CREATE INDEX IF NOT EXISTS idx_attendance_employee_date_status
    ON attendance (employee_id, attendance_date, status);

CREATE INDEX IF NOT EXISTS idx_ot_requests_status_date_emp
    ON ot_requests (status, ot_date, employee_id);

CREATE INDEX IF NOT EXISTS idx_leave_requests_status_dates_emp
    ON leave_requests (status, start_date, end_date, employee_id);