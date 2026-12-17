// Stage 5-9 API calls: expenses, asset handovers, offboarding, reports, feature flags.
// URLs live in services/endpoints.js.
import { request } from "./api";
import { ENDPOINTS } from "./endpoints";

// backend may answer a plain list, { content: [...] } or { rows: [...] }
export const toList = (data) => {
  if (Array.isArray(data)) return data;
  return data?.rows || data?.content || data?.items || data?.data || [];
};

const post = (url, body) => request(url, { method: "POST", body: JSON.stringify(body) });

// ---------- Expenses (S-5.3) ----------
export const getPendingExpenses = async () => toList(await request(`${ENDPOINTS.expenses}?status=PENDING`));
// Expense flow: PENDING -> MANAGER_APPROVED (manager / HR / super admin) -> FINANCE_APPROVED (finance / super admin) -> PAID.
// The review page needs the first two steps; each list is loaded on its own so one failing call does not hide the other.
export const getExpensesToReview = async () => {
  const [a, b] = await Promise.allSettled([
    request(`${ENDPOINTS.expenses}?status=PENDING`),
    request(`${ENDPOINTS.expenses}?status=MANAGER_APPROVED`),
  ]);
  if (a.status === "rejected" && b.status === "rejected") throw a.reason;
  return [...(a.status === "fulfilled" ? toList(a.value) : []), ...(b.status === "fulfilled" ? toList(b.value) : [])];
};
export const approveExpense = (id, comment = "") => post(ENDPOINTS.expenseApprove(id), { comment });
export const rejectExpense = (id, comment) => post(ENDPOINTS.expenseReject(id), { comment });

// ---------- Asset handovers (S-5.1) ----------
export const getPendingHandovers = async () => toList(await request(ENDPOINTS.assetHandoversPending));
export const approveHandover = (id, comment = "") => post(ENDPOINTS.assetHandoverApprove(id), { comment });

// ---------- Offboarding (S-5.2) ----------
export const OFFBOARDING_LANES = [
  { key: "HR_PENDING", label: "HR clearance" },
  { key: "IT_PENDING", label: "IT clearance" },
  { key: "FINANCE_PENDING", label: "Finance clearance" },
  { key: "COMPLETED", label: "Completed" },
];
export const getOffboarding = async () => toList(await request(ENDPOINTS.offboarding));
export const moveOffboarding = (id, status) =>
  request(ENDPOINTS.offboardingRecord(id), { method: "PATCH", body: JSON.stringify({ status }) });

// ---------- Reports (S-8.1) ----------
export const getDepartments = async () => toList(await request(ENDPOINTS.departments));
export const getReportPage = async ({ reportType, fromDate, toDate, departmentId, page = 0, size = 500 }) => {
  const q = new URLSearchParams({ reportType, page: String(page), size: String(size) });
  if (fromDate) q.set("fromDate", fromDate);
  if (toDate) q.set("toDate", toDate);
  if (departmentId) q.set("departmentId", departmentId);
  const data = await request(`${ENDPOINTS.reports}?${q}`);
  return { rows: toList(data), totalPages: data?.totalPages ?? 1, totalElements: data?.totalElements };
};

// ---------- Feature flags (S-9.1) ----------
export const getOrgFlags = async (orgId) => toList(await request(ENDPOINTS.organizationFeatureFlags(orgId)));
export const setOrgFlag = (orgId, key, enabled) =>
  request(ENDPOINTS.organizationFeatureFlag(orgId, key), { method: "PUT", body: JSON.stringify({ enabled }) });
export const getMyFlags = async () => {
  const data = await request(ENDPOINTS.myFeatureFlags);
  if (data?.flags && !Array.isArray(data.flags)) return data.flags; // { KEY: true/false }
  const out = {};
  (data?.items || []).forEach((f) => { out[f.flagKey] = !!f.enabled; });
  return out;
};

// ---------- Assets admin (S-06) ----------
export const getAssets = async () => toList(await request(ENDPOINTS.assets));
export const createAsset = (data) => post(ENDPOINTS.assets, data);
export const assignAsset = (id, data) => post(ENDPOINTS.assetAssign(id), data);
export const returnAsset = (id, data) => post(ENDPOINTS.assetReturn(id), data);

// ---------- Geofence & Wi-Fi (S-02) ----------
export const getGeofence = () => request(ENDPOINTS.geofence);
export const saveGeofence = (data) => request(ENDPOINTS.geofence, { method: "PUT", body: JSON.stringify(data) });

// ---------- Overtime + Missed-punch regularization (S-04) ----------
// employee side: submit + list own requests (fields confirmed by backend: OtRequest / TimeRegularizationRequest)
export const submitOvertime = (data) => post(ENDPOINTS.overtimeRequests, data); // { otDate, otHours, reason }
// T-04: the missed-punch request carries a proof file (PDF / JPG / PNG, max 5 MB) -> multipart/form-data.
// Fields: employeeId, attendanceDate, missedType, requestedCheckIn, requestedCheckOut, reason, proof
// (Confirm the field name "proof" with Naresh when the regularization PR is final.)
export const submitRegularization = (data) => {
  const { proof, ...fields } = data || {};
  if (!proof) return post(ENDPOINTS.regularizations, fields);
  const form = new FormData();
  Object.entries(fields).forEach(([k, v]) => v !== undefined && v !== null && form.append(k, String(v)));
  form.append("proof", proof);
  return request(ENDPOINTS.regularizations, { method: "POST", body: form });
};
export const getMyOvertime = async () => toList(await request(ENDPOINTS.overtimeRequests));
export const getMyRegularizations = async () => toList(await request(ENDPOINTS.regularizations));
// HR: start an offboarding (the card then appears on the Kanban board)
export const startOffboarding = (data) => post(ENDPOINTS.offboarding, data); // { employeeId, resignationDate, lastWorkingDay, reason }
export const getEmployeeOptions = async () => toList(await request("/api/v1/employees"));

export const getPendingOvertime = async () => toList(await request(ENDPOINTS.overtimePending));
export const getPendingRegularizations = async () => toList(await request(ENDPOINTS.regularizationsPending));
export const getRegularizationsByStatus = async (status) =>
  toList(await request(`${ENDPOINTS.regularizations}?status=${status}`));
export const approveOvertime = (id, comment = "") => post(ENDPOINTS.overtimeApprove(id), { comment });
export const rejectOvertime = (id, comment) => post(ENDPOINTS.overtimeReject(id), { comment });
export const approveRegularization = (id, comment = "") => post(ENDPOINTS.regularizationApprove(id), { comment });
export const rejectRegularization = (id, comment) => post(ENDPOINTS.regularizationReject(id), { comment });
export const hrRegularize = (id) => post(ENDPOINTS.regularizationHr(id), {});
export const bulkOvertime = (ids, action, comment = "") => post(ENDPOINTS.overtimeBulk, { ids, action, comment });
export const bulkRegularization = (ids, action, comment = "") =>
  post(ENDPOINTS.regularizationBulk, { ids, action, comment });

// ---------- Login token refresh (S-01) ----------
export const refreshLoginToken = () => request(ENDPOINTS.authRefresh, { method: "POST" });
