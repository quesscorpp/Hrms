// T-37 .. T-44  Employee self-service (ESS) API calls.
// URLs are in services/endpoints.js (Srilekha's S-37 zip adds employeeProfile + holidays).
import { request } from "./api";
import { ENDPOINTS } from "./endpoints";
import { getAttendance } from "./attendanceService";

// true when the backend does not have this API yet
export const isNotReady = (err) =>
  /\b(404|405|501)\b|not found|no static resource|method not allowed/i.test(err?.message || "");

// ---------- T-39 My attendance ----------
// Uses the same history API as HR. Only my own days are kept
// (the backend should already return only my records for an EMPLOYEE login).
export const getMyAttendance = async (employeeId, { from, to }) => {
  const all = await getAttendance({ from, to });
  return all
    .filter((r) => r.employeeId === undefined || String(r.employeeId) === String(employeeId))
    .sort((a, b) => b.date.localeCompare(a.date));
};

// ---------- T-42 Profile ----------
// GET /api/v1/employees/{id}
// Uses GET /api/v1/employees/me (found by the login email), so a wrong or missing
// employeeId in the saved session can no longer break the page. Falls back to /{id}.
export const getMyProfile = async (id) => {
  let d;
  try {
    d = await request("/api/v1/employees/me");
  } catch (err) {
    if (!id) throw err;
    d = await request(ENDPOINTS.employeeProfile(id));
  }
  const pick = (v) => (v && typeof v === "object" ? v.name : v) || "";
  return {
    code: d.employeeCode || "",
    name: d.fullName || `${d.firstName || ""} ${d.lastName || ""}`.trim(),
    email: d.email || "",
    phone: d.phone || "",
    department: pick(d.department),
    designation: pick(d.designation),
    joiningDate: String(d.joiningDate || d.dateOfJoining || "").slice(0, 10),
    manager: pick(d.reportingManager || d.manager),
    status: d.status || "",
    emergencyName: d.emergencyContactName || "",
    emergencyPhone: d.emergencyContactPhone || "",
    bankName: d.bankName || "",
    // backend (Naresh) sends bankAccountNumber
    accountNumber: d.bankAccountNumber || d.accountNumber || "",
    ifsc: d.ifscCode || "",
  };
};

// PUT /api/v1/employees/{id}   - ONLY the fields an employee may change
// Naresh: employees save their own profile with PUT /api/v1/employees/me/profile
// Only the fields the backend has: emergency name + phone, bank name, account number, IFSC.
export const updateMyProfile = (_id, f) =>
  request(ENDPOINTS.myProfile, {
    method: "PUT",
    body: JSON.stringify({
      emergencyContactName: f.emergencyName.trim(),
      emergencyContactPhone: f.emergencyPhone.trim(),
      bankName: f.bankName.trim(),
      bankAccountNumber: f.accountNumber.trim(),
      ifscCode: f.ifsc.trim().toUpperCase(),
    }),
  });

// ---------- T-44 Holidays ----------
// GET /api/v1/holidays?year=2026  ->  [{ date: "2026-01-26", name: "Republic Day", type: "NATIONAL" }]
// HR Admin / Super Admin may have no employee record (so the backend cannot guess their
// organization). For them we send organizationId from the login. Normal employees never send it.
const adminOrgQuery = () => {
  try {
    const user = JSON.parse(localStorage.getItem("user") || "{}");
    const role = user.role && typeof user.role === "object" ? user.role.name : user.role;
    const orgId = user.organizationId ?? user.organization?.id;
    return ["HR_ADMIN", "SUPER_ADMIN"].includes(role) && orgId ? { organizationId: orgId } : {};
  } catch {
    return {};
  }
};

// POST /api/v1/holidays  (HR Admin / Super Admin only)  body: { holidayDate: "2026-12-25", name, occasion, active }
export const createHoliday = ({ date, name, occasion }) =>
  request(`${ENDPOINTS.holidays}?${new URLSearchParams(adminOrgQuery()).toString()}`, {
    method: "POST",
    body: JSON.stringify({ holidayDate: date, name: name.trim(), occasion: (occasion || "").trim(), active: true }),
  });

// DELETE /api/v1/holidays/{id}  (HR Admin / Super Admin only)
export const deleteHoliday = (id) => request(`${ENDPOINTS.holidays}/${id}`, { method: "DELETE" });

export const getHolidays = async (year) => {
  const query = new URLSearchParams({ year, ...adminOrgQuery() }).toString();
  const data = await request(`${ENDPOINTS.holidays}?${query}`);
  const list = Array.isArray(data) ? data : data?.holidays || data?.content || [];
  return list
    .map((h) => ({
      id: h.id ?? `${h.date}-${h.name}`,
      date: String(h.date || h.holidayDate || "").slice(0, 10),
      name: h.name || h.title || h.description || "Holiday",
      // backend sends "occasion" (for example "National holiday")
      type: String(h.occasion || h.type || h.category || ""),
    }))
    .filter((h) => h.date)
    .sort((a, b) => a.date.localeCompare(b.date));
};
