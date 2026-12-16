import { request } from "../api";
import { ENDPOINTS } from "../endpoints";
import { readSession } from "./utils/useSession";

// ------------------------------------------------------------------------------------------
// ASK NARESH TO CONFIRM (Swagger): the 2 break paths and the break fields of /attendance/today.
// The backend code I was given has no break API. Change a path here only; nothing else needs editing.
// ------------------------------------------------------------------------------------------
export const PATHS = {
  breakStart: "/api/v1/attendance/break/start",
  breakEnd: "/api/v1/attendance/break/end",
};

const json = (path, body) => request(path, { method: "POST", body: JSON.stringify(body) });
const form = (path, fields) => {
  const fd = new FormData();
  Object.entries(fields).forEach(([k, v]) => v !== undefined && v !== null && fd.append(k, v));
  return request(path, { method: "POST", body: fd });
};

// ---- T-04 (already in use by /my-requests) ----
export const requestOvertime = (body) => json(ENDPOINTS.overtimeRequests, body);
export const requestMissedPunch = (fields) => form(ENDPOINTS.regularizations, fields);

// ---- T-03 breaks ----
// If the server has no break API yet (404/405), the break is kept on THIS device only, so the buttons, the
// paused timer and the Break column still work. When Naresh adds the API it is used automatically.
const todayKey = () => new Date().toLocaleDateString("en-CA");
const storeKey = (employeeId, date) => `hrms-breaks-${employeeId}-${date}`;
const noApi = (e) => /\((404|405)\)|no static resource|not found|no handler/i.test(String(e?.message || ""));

export function getLocalBreaks(employeeId, date = todayKey()) {
  try { return JSON.parse(localStorage.getItem(storeKey(employeeId, date)) || "[]"); } catch { return []; }
}
const clearLocal = (employeeId) => { try { localStorage.removeItem(storeKey(employeeId, todayKey())); } catch {} };
const saveLocal = (employeeId, list) => { try { localStorage.setItem(storeKey(employeeId, todayKey()), JSON.stringify(list)); } catch {} };

export function localBreakMinutes(employeeId, date) {
  const total = getLocalBreaks(employeeId, date).reduce((sum, b) => {
    const s = Date.parse(b.start), e = b.end ? Date.parse(b.end) : null;
    return e ? sum + Math.max(0, Math.round((e - s) / 60000)) : sum;
  }, 0);
  return total || null;
}

export async function startBreak(employeeId) {
  const list = getLocalBreaks(employeeId);
  try { const r = await json(PATHS.breakStart, { employeeId: Number(employeeId) }); clearLocal(employeeId); return r; }
  catch (e) {
    if (!noApi(e)) throw e;
    if (list.some((b) => !b.end)) throw new Error("A break is already running.");
    saveLocal(employeeId, [...list, { start: new Date().toISOString(), end: null }]);
    return { local: true };
  }
}
export async function endBreak(employeeId) {
  const list = getLocalBreaks(employeeId);
  try { const r = await json(PATHS.breakEnd, { employeeId: Number(employeeId) }); clearLocal(employeeId); return r; }
  catch (e) {
    if (!noApi(e)) throw e;
    if (!list.some((b) => !b.end)) throw new Error("No break is running.");
    saveLocal(employeeId, list.map((b) => (b.end ? b : { ...b, end: new Date().toISOString() })));
    return { local: true };
  }
}

// ---- T-02 secure check-in ----
// Same device id key as services/attendanceService.js, so the device binding stays consistent.
export function getDeviceId() {
  try {
    let id = localStorage.getItem("hrms-device-id");
    if (!id) { id = (crypto.randomUUID && crypto.randomUUID()) || String(Date.now()); localStorage.setItem("hrms-device-id", id); }
    return id;
  } catch { return undefined; }
}

// Normal check-in body (same as before) + accuracy + a small selfie. Spring ignores fields it does not know,
// so this works today; the server starts storing/verifying the selfie when Naresh adds "selfieImage".
export const secureCheckIn = ({ employeeId, latitude, longitude, accuracy, selfieImage }) =>
  json(ENDPOINTS.attendanceCheckIn, {
    employeeId: Number(employeeId), latitude, longitude, accuracy, deviceId: getDeviceId(), selfieImage,
  });

// used by My Attendance: break minutes saved on this device for a date (only when the server sent none)
export const localBreakMinutesFor = (date) => localBreakMinutes(readSession().employeeId, date);
