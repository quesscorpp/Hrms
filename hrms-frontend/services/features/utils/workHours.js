// T-05: one place that calculates working hours, so the table and the total always agree.
// Accepts "09:05", "09:05:00", "2026-12-16T09:05:00", or [y, m, d, h, mi, s].

export function toMinutesOfDay(v) {
  if (v === null || v === undefined || v === "") return null;
  if (Array.isArray(v)) return v.length >= 5 ? v[3] * 60 + v[4] : null;
  const s = String(v).trim();
  const t = s.match(/(?:T|\s|^)(\d{1,2}):(\d{2})(?::(\d{2}))?/);
  if (t) return Number(t[1]) * 60 + Number(t[2]);
  const ms = Date.parse(s);
  if (Number.isNaN(ms)) return null;
  const d = new Date(ms);
  return d.getHours() * 60 + d.getMinutes();
}

// total minutes worked = (check-out - check-in) - breaks. Overnight shifts add 24h.
export function calcWorkingMinutes(record) {
  const inM = toMinutesOfDay(record?.checkIn);
  const outM = toMinutesOfDay(record?.checkOut);
  if (inM === null || outM === null) {
    return Number.isFinite(record?.workingMinutes) ? record.workingMinutes : null; // not finished: use the server value
  }
  let gross = outM - inM;
  if (gross < 0) gross += 24 * 60; // overnight
  const brk = Math.max(0, Number(record?.breakMinutes) || 0);
  return Math.max(0, gross - brk);
}

export const sumMinutes = (records) =>
  records.reduce((sum, r) => sum + (calcWorkingMinutes(r) || 0), 0);
