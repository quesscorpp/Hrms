// T-44 Holiday calendar -> GET /api/v1/holidays?year=YYYY
// Expected item: { id, date: "2026-12-25", name: "Christmas" }  (description optional)
import api from "./api";
import { ENDPOINTS } from "../endpoints";

export const getHolidays = (year) => api.get(ENDPOINTS.holidays, { params: { year } });

export const normalizeHolidays = (d) => {
  const list = Array.isArray(d) ? d : d?.holidays ?? d?.content ?? [];
  return list
    .map((h, i) => ({
      id: h.id ?? i,
      date: String(h.date || h.holidayDate || "").slice(0, 10),
      name: h.name || h.title || h.holidayName || "Holiday",
      // T-08: occasion shown in the hover tooltip
      occasion: h.occasion || h.holidayType || h.type || h.description || "",
    }))
    .filter((h) => h.date)
    .sort((a, b) => a.date.localeCompare(b.date));
};
