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
