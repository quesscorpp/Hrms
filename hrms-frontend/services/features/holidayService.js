// T-44 Holiday calendar -> GET /api/v1/holidays?organizationId=ID&year=YYYY
// Expected item: { id, date: "2026-12-25", name: "Christmas", occasion?: "..." }
import api from "./api";
import { request } from "../api";
import { ENDPOINTS } from "../endpoints";

// The backend needs organizationId. It comes from the logged-in user's employee record
// (GET /api/v1/employees/me -> organization.id) and is remembered after the first call.
let cachedOrganizationId = null;
const getOrganizationId = async () => {
  if (cachedOrganizationId) return cachedOrganizationId;
  try {
    const user = JSON.parse(localStorage.getItem("user") || "{}");
    const saved = user.organizationId ?? user.organization?.id;
    if (saved) return (cachedOrganizationId = saved);
  } catch {
    /* ignore and ask the backend */
  }
  const me = await request("/api/v1/employees/me");
  const id = me?.organization?.id ?? me?.organizationId;
  if (!id) throw new Error("Your employee record is not linked to an organization. Ask HR to set it.");
  return (cachedOrganizationId = id);
};

export const getHolidays = async (year) => {
  const organizationId = await getOrganizationId();
  return api.get(ENDPOINTS.holidays, { params: { organizationId, year } });
};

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
