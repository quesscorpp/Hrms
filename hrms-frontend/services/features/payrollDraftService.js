import api from "./api";

// ---- Switches (both are ON now: Naresh's backend has them on main) ----
// PUT /payroll/{id}/adjust saves the "reason" in the audit log.
export const SEND_REASON = true;
// GET /payroll/{id}/audit-log returns the history of one payroll row (PR #45).
export const AUDIT_LOG_ENABLED = true;

// T-23 / T-31 Approve / Reject Selected (Naresh, branch after the Dec 17 deploy freeze):
// PUT /api/v1/payroll/draft/{payrollId}/review   { status: "APPROVED" | "REJECTED", reason }
// If the server does not have it yet (404 / 405) the page keeps the marks in this browser only.
export const reviewPayroll = (payrollId, { status, reason }) =>
  api.put(`/payroll/draft/${payrollId}/review`, { status, reason: reason || "" });

// GET http://localhost:8080/api/v1/payroll/draft/2026-10
export const getPayrollDraft = (month) => api.get(`/payroll/draft/${month}`);

// PUT http://localhost:8080/api/v1/payroll/{id}/adjust
// Server recalculates Net Salary and writes the audit log entry.
export const adjustPayroll = (payrollId, { grossSalary, totalDeductions, reason }) => {
  const body = { grossSalary, totalDeductions };
  if (SEND_REASON && reason) body.reason = reason;
  return api.put(`/payroll/${payrollId}/adjust`, body);
};

// GET /api/v1/payroll/{id}/audit-log  -> history of ONE payroll row, newest first ([] if none).
// The first argument is unused (the history modal still passes a batch id).
export const getEntryAuditLog = (_unused, payrollId) =>
  api.get(`/payroll/${payrollId}/audit-log`);