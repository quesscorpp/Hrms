// T-5.1 / T-5.2  Employee self-service: my assets, my expense claims, my offboarding.
// URLs live in endpoints.js. Every call is scoped to the logged-in employee id.
import { request, fetchBlobUrl } from "./api";
import { ENDPOINTS } from "./endpoints";
import { toList } from "./workflowService";

const json = (method, body) => ({ method, body: JSON.stringify(body) });

// ---------- Assets ----------
export const getMyAssets = async (employeeId) =>
  toList(await request(`${ENDPOINTS.assets}?employeeId=${encodeURIComponent(employeeId)}`));

// ---------- Expenses ----------
export const EXPENSE_CATEGORIES = ["TRAVEL", "FOOD", "ACCOMMODATION", "FUEL", "INTERNET", "OFFICE_SUPPLIES", "TRAINING", "OTHER"];
export const MAX_RECEIPT_BYTES = 5 * 1024 * 1024;
export const RECEIPT_TYPES = ["application/pdf", "image/jpeg", "image/png", "image/webp"];

export const getMyExpenses = async (employeeId) =>
  toList(await request(`${ENDPOINTS.expenses}?employeeId=${encodeURIComponent(employeeId)}`));

export const submitExpense = (data) => request(ENDPOINTS.expenses, json("POST", data));

export const uploadExpenseReceipt = (id, file) => {
  const form = new FormData();
  form.append("file", file);
  return request(ENDPOINTS.expenseReceiptUpload(id), { method: "POST", body: form });
};

// receipt is downloaded WITH the login token and shown from a temporary blob: URL (no storage path is exposed)
export const getReceiptBlobUrl = (id) => fetchBlobUrl(ENDPOINTS.expenseReceipt(id));

// ---------- Offboarding ----------
const is404 = (e) => /\b404\b|not found|no offboarding/i.test(e?.message || "");

// latest offboarding record of this employee, or null when none exists
export const getMyOffboarding = async (employeeId) => {
  try {
    return await request(ENDPOINTS.offboardingByEmployee(employeeId));
  } catch (e) {
    if (is404(e)) return null;
    throw e;
  }
};

export const getOffboardingSummary = (id) => request(ENDPOINTS.offboardingSummary(id));
export const submitHandoverNotes = (id, handoverNotes) =>
  request(ENDPOINTS.offboardingHandover(id), json("PUT", { handoverNotes }));
