// T-5.3  Team leave calendar helpers (pure functions, easy to test, fast for 50+ employees).
import { toISO } from "./calendarHelpers.js";

const iso10 = (v) => String(v || "").slice(0, 10);
const parse = (s) => {
  const [y, m, d] = iso10(s).split("-").map(Number);
  return y ? new Date(y, m - 1, d) : null;
};

export const empId = (r) => String(r.employeeId ?? r.employee?.id ?? r.employeeName ?? r.fullName ?? "?");
export const empName = (r) =>
  r.employeeName || r.fullName || r.employee?.name || [r.firstName, r.lastName].filter(Boolean).join(" ") || `Employee ${empId(r)}`;
export const initials = (name) =>
  String(name).split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0].toUpperCase()).join("") || "?";

// colour per employee: golden-angle hue spread keeps 50+ people visually apart.
// Each hue is darkened until white text on it reaches 4.5:1 (yellow and green need to be darker than blue).
const SATURATION = 0.62;
const luminance = (h, l) => {
  const channel = (n) => {
    const k = (n + h / 30) % 12;
    const c = l - SATURATION * Math.min(l, 1 - l) * Math.max(-1, Math.min(k - 3, 9 - k, 1));
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * channel(0) + 0.7152 * channel(8) + 0.0722 * channel(4);
};
export const colorFor = (index) => {
  const hue = Math.round((index * 137.508) % 360);
  let light = index % 2 ? 34 : 40;
  while (light > 15 && 1.05 / (luminance(hue, light / 100) + 0.05) < 4.6) light -= 1;
  return `hsl(${hue} ${SATURATION * 100}% ${light}%)`;
};

// leaves: [{ employeeId, employeeName, leaveType, startDate, endDate, status }]
// returns { days: { 5: [entry,...] }, people: [{id,name,color,count}] }  (entry = { id, name, type, start, end, color, initials })
export function buildLeaveMonth(leaves, year, month) {
  const first = new Date(year, month, 1);
  const last = new Date(year, month + 1, 0);
  const daysInMonth = last.getDate();
  const palette = new Map(); // id -> { id, name, color, count }
  const ordered = [...(Array.isArray(leaves) ? leaves : [])].sort((a, b) => empName(a).localeCompare(empName(b)));
  const days = {};
  ordered.forEach((l) => {
    if (String(l.status || "APPROVED").toUpperCase() !== "APPROVED") return;
    const s = parse(l.startDate || l.fromDate);
    const e = parse(l.endDate || l.toDate);
    if (!s || !e || e < first || s > last) return;
    const id = empId(l);
    if (!palette.has(id)) palette.set(id, { id, name: empName(l), color: colorFor(palette.size), count: 0 });
    const p = palette.get(id);
    p.count += 1;
    const from = s < first ? 1 : s.getDate();
    const to = e > last ? daysInMonth : e.getDate();
    const type = l.leaveType?.name || l.leaveType || "Leave";
    const entry = { id, name: p.name, type, start: iso10(l.startDate || l.fromDate), end: iso10(l.endDate || l.toDate), color: p.color, initials: initials(p.name) };
    for (let d = from; d <= to; d++) (days[d] = days[d] || []).push(entry);
  });
  return { days, people: [...palette.values()] };
}

// holidays: [{ date: "2026-12-25", name, type }] -> { 25: { name, type } }
export function holidaysByDay(holidays, year, month) {
  const out = {};
  (holidays || []).forEach((h) => {
    const k = iso10(h.date);
    if (k.startsWith(`${toISO(year, month, 1).slice(0, 8)}`)) out[Number(k.slice(8, 10))] = h;
  });
  return out;
}
