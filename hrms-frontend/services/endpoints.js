// ALL backend URLs live here. If Naresh changes a URL, change ONLY this file.
// Base URL (http://localhost:8080) comes from NEXT_PUBLIC_API_URL in .env.local
export const ENDPOINTS = {
  // S-4 Add User
  roles: "/api/v1/roles",
  createUser: "/api/v1/users",
   

  // S-6 Recruitment
  candidates: "/api/v1/recruitment/candidates",
  candidateStatus: (id) => `/api/v1/recruitment/candidates/${id}/status`,
  convertCandidate: (id) => `/api/v1/recruitment/candidates/${id}/convert`,
  jobOpenings: "/api/v1/recruitment/job-openings",

  // S-7 Documents
  documents: "/api/v1/documents",
  documentFile: (id) => `/api/v1/documents/${id}/file`,
  documentVerify: (id) => `/api/v1/documents/${id}/verify`,
  documentReject: (id) => `/api/v1/documents/${id}/reject`,
  documentReupload: (id) => `/api/v1/documents/${id}/request-reupload`,
  // S-10 / T-40 leave attachment: ask the backend for an S3 upload address (Naresh)
  documentPresign: "/api/v1/s3/documents/presigned-url", // POST { fileName, contentType, fileSizeBytes, employeeId }
  documentLocalUpload: "/api/v1/s3/documents/local-upload", // POST multipart { key, file }  (local dev only)

  // S-8 Shift Management        GET, POST  |  PUT, DELETE /shifts/{id}
  shifts: "/api/v1/shifts",
  shift: (id) => `/api/v1/shifts/${id}`,

  // S-9 Attendance History      GET ?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD
  attendanceHistory: "/api/v1/attendance/history",
  attendanceDaily: (date) => `/api/v1/attendance/daily/${date}`,

  // T-8 Employee check-in/check-out (confirm these routes with Naresh)
  attendanceToday: (employeeId) => `/api/v1/attendance/today/${employeeId}`,
  attendanceCheckIn: "/api/v1/attendance/check-in",
  attendanceCheckOut: "/api/v1/attendance/check-out",

  // S-10 Apply for Leave
  leavePolicies: "/api/v1/leave/policies", // GET  leave types
  employeeLeaveBalances: (employeeId) => `/api/v1/employees/${employeeId}/leave-balances`, // GET
  leaves: "/api/v1/leaves", // POST apply  |  GET ?status=PENDING  (also ?employeeId=)

  // S-11 Manager approvals      POST body { comment }
  leavePendingApprovals: "/api/v1/leaves/pending-approvals", // GET only PENDING leaves I may approve (never my own)
  leaveApprove: (id) => `/api/v1/leaves/${id}/approve`,
  leaveReject: (id) => `/api/v1/leaves/${id}/reject`,
  leaveAttachment: (id) => `/api/v1/leaves/${id}/attachment`, // GET { url }  (short-lived link)
  managerTeam: "/api/v1/manager/team", // GET  [{ id, employeeCode, name, department, designation }]

  // HRMS-29 / HRMS-35 Teams and Projects (HR Admin and Super Admin edit, a Manager sees only own)
  teams: "/api/v1/teams", // GET, POST
  team: (id) => `/api/v1/teams/${id}`, // PUT, DELETE
  teamMembers: (id) => `/api/v1/teams/${id}/members`, // POST { employeeId }
  teamMember: (id, employeeId) => `/api/v1/teams/${id}/members/${employeeId}`, // DELETE
  projects: "/api/v1/projects", // GET (?teamId= ?departmentId=), POST { name, teamId }
  project: (id) => `/api/v1/projects/${id}`, // PUT, DELETE

  // S-12 Salary Structure
  payrollComponents: "/api/v1/payroll/components", // POST
  payrollStructure: "/api/v1/payroll/structure", // POST

  // S-15 Payroll Processing
  payrollProcess: (month) => `/api/v1/payroll/process/${month}`, // POST, month = YYYY-MM

  // S-17 .. S-20 Payroll (ASSUMED URLs - confirm with Naresh / Varma)
  payrollProcessStatus: (month) => `/api/v1/payroll/process/${month}/status`, // GET progress
  payrollProcessErrors: (month) => `/api/v1/payroll/process/${month}/errors`, // GET failed employees
  statutoryConfig: "/api/v1/payroll/statutory-config", // GET, PUT
  ptSlabs: "/api/v1/payroll/professional-tax-slabs", // GET, POST
  ptSlab: (id) => `/api/v1/payroll/professional-tax-slabs/${id}`, // PUT, DELETE

  // N-18 / N-19 Payroll batches: DRAFT -> PROCESSING -> APPROVED -> LOCKED
  payrollBatches: "/api/v1/payroll/batches", // GET all, POST { payrollMonth }
  payrollBatch: (month) => `/api/v1/payroll/batches/${month}`, // GET summary of one month
  payrollBatchStatus: (id) => `/api/v1/payroll/batches/${id}/status`, // PUT { status }
  payrollBatchApprove: (id) => `/api/v1/payroll/batches/${id}/approve`, // PUT
  payrollBatchLock: (id) => `/api/v1/payroll/batches/${id}/lock`, // PUT

  // N-21 .. N-28 (Naresh, on main)
  payrollReconcile: (month) => `/api/v1/payroll/reconcile/${month}`, // GET  (S-23)
  payrollAuditLogs: (month) => `/api/v1/payroll/audit-logs/${month}`, // GET
  evaluateFormula: "/api/v1/payroll/evaluate-formula", // POST (S-21)
  calculateArrears: "/api/v1/payroll/calculate-arrears", // POST

  // Stage 4 (Naresh N-4.1 / N-4.2)
  payrollFreeze: "/api/v1/payroll/freeze", // GET { enabled, reason, updatedBy, updatedAt } / PUT { enabled, reason }
  payrollProcessAsync: (month) => `/api/v1/payroll/process-async/${month}`, // POST -> 202 { jobId, status, statusUrl }
  payrollJob: (jobId) => `/api/v1/payroll/jobs/${jobId}`, // GET job status
  payrollDraftMonth: (month) => `/api/v1/payroll/draft/${month}`, // GET payroll records of the month
  payrollAdjust: (id) => `/api/v1/payroll/${id}/adjust`, // PUT { grossSalary, totalDeductions, reason }
  payrollCalculateSingle: (employeeId) => `/api/v1/payroll/calculate-single/${employeeId}`, // POST

  // Stage 5-9 (Naresh, confirmed Dec 14)
  expenses: "/api/v1/expenses", // GET ?status=PENDING
  expenseApprove: (id) => `/api/v1/expenses/${id}/approve`, // POST { comment }
  expenseReject: (id) => `/api/v1/expenses/${id}/reject`, // POST { comment }  (comment is mandatory)
  expenseReceipt: (id) => `/api/v1/expenses/${id}/receipt`, // GET file (needs the login token)
  assetHandoversPending: "/api/v1/assets/handovers/pending", // GET
  assetHandoverApprove: (id) => `/api/v1/assets/handovers/${id}/approve`, // POST { comment }
  authRefresh: "/api/v1/auth/refresh", // POST (Bearer token) -> new token, expiresInMinutes, expiresAt
  geofence: "/api/v1/attendance/geofence", // GET / PUT (HR Admin, Super Admin)
  overtimeRequests: "/api/v1/overtime/requests", // GET ?status=
  overtimePending: "/api/v1/overtime/requests/pending-approvals", // GET
  overtimeApprove: (id) => `/api/v1/overtime/requests/${id}/approve`, // POST { comment }
  overtimeReject: (id) => `/api/v1/overtime/requests/${id}/reject`, // POST { comment } mandatory
  overtimeBulk: "/api/v1/overtime/requests/bulk-action", // POST { ids, action, comment }
  regularizations: "/api/v1/attendance/regularizations", // GET ?status=
  regularizationsPending: "/api/v1/attendance/regularizations/pending-approvals", // GET
  regularizationApprove: (id) => `/api/v1/attendance/regularizations/${id}/approve`,
  regularizationReject: (id) => `/api/v1/attendance/regularizations/${id}/reject`,
  regularizationHr: (id) => `/api/v1/attendance/regularizations/${id}/hr-regularize`, // HR final step
  regularizationBulk: "/api/v1/attendance/regularizations/bulk-action",
  assets: "/api/v1/assets", // GET ?status=&employeeId=  |  POST create
  asset: (id) => `/api/v1/assets/${id}`, // DELETE
  assetAssign: (id) => `/api/v1/assets/${id}/assign`, // POST { employeeId, conditionStatus, handoverNotes }
  assetReturn: (id) => `/api/v1/assets/${id}/return`, // POST { conditionStatus, handoverNotes }
  offboarding: "/api/v1/offboarding", // GET
  offboardingByEmployee: (employeeId) => `/api/v1/offboarding/employee/${employeeId}`, // GET latest record (404 = none)
  offboardingSummary: (id) => `/api/v1/offboarding/${id}`, // GET { offboarding, unreturnedAssetsCount, handoverReadOnly, blockers }
  offboardingHandover: (id) => `/api/v1/offboarding/${id}/handover-notes`, // PUT { handoverNotes } (locks after first save)
  expenseReceiptUpload: (id) => `/api/v1/expenses/${id}/receipt`, // POST multipart { file }  (<= 5 MB, PDF/JPEG/PNG/WEBP)
  offboardingRecord: (id) => `/api/v1/offboarding/${id}`, // PATCH { status }
  reports: "/api/v1/reports", // GET reportType, fromDate, toDate, departmentId, page, size
  organizationFeatureFlags: (orgId) => `/api/v1/organizations/${orgId}/feature-flags`, // GET
  organizationFeatureFlag: (orgId, key) => `/api/v1/organizations/${orgId}/feature-flags/${key}`, // PUT { enabled }
  myFeatureFlags: "/api/v1/feature-flags/me", // GET { organizationId, flags, items }

  // S-37..S-44 (ASSUMED URLs - confirm with Naresh / Varma)
  createEmployee: "/api/v1/employees", // POST
  departments: "/api/v1/departments", // GET, POST
  department: (id) => `/api/v1/departments/${id}`, // PUT, DELETE
  designations: "/api/v1/designations", // GET, POST
  designation: (id) => `/api/v1/designations/${id}`, // PUT, DELETE
  leavePolicy: (id) => `/api/v1/leave/policies/${id}`, // PUT, DELETE  (GET + POST use leavePolicies)

  // T-37..T-44 (ASSUMED URLs - confirm with Naresh)
  employeeProfile: (id) => `/api/v1/employees/${id}`, // GET (own record for EMPLOYEE)
  myProfile: "/api/v1/employees/me/profile", // PUT - employee edits emergency contact + bank
  holidays: "/api/v1/holidays", // GET ?year=YYYY

  // Dashboard
  //employees: "/api/employees",
   employees: "/api/v1/employees",
};
