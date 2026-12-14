// T-44 Holiday calendar -> GET /api/v1/holidays?year=YYYY  (plain JSON array)
// Item: { id, date: "2026-01-26", name: "Republic Day", occasion: "National holiday", active: true }
import api from "./api";
import { ENDPOINTS } from "../endpoints";

// organizationId is optional now: the backend uses the logged-in employee's organization.
// A normal employee asking for another organization gets 403, so we never send it.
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

export const getHolidays = (year) => api.get(ENDPOINTS.holidays, { params: { year, ...adminOrgQuery() } });

export const normalizeHolidays = (d) => {
  const list = Array.isArray(d) ? d : d?.holidays ?? d?.content ?? [];
  return list
    .map((h, i) => ({
      id: h.id ?? i,
      date: String(h.date || h.holidayDate || "").slice(0, 10),
      name: h.name || h.title || h.holidayName || "Holiday",
      // occasion shown in the hover tooltip
      occasion: h.occasion || h.holidayType || h.type || h.description || "",
    }))
    .filter((h) => h.date)
    .sort((a, b) => a.date.localeCompare(b.date));
};
