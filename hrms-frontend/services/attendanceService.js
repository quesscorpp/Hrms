import { request } from "./api";
import { ENDPOINTS } from "./endpoints";

// ---------- statuses (SRS 5.8) ----------
// "badge" = colours of the status pill. LATE is orange so it stands out.
export const STATUSES = [
  { key: "PRESENT", label: "Present", badge: "bg-green-500/15 text-green-400" },
  { key: "LATE", label: "Late", badge: "bg-orange-500/20 text-orange-400" },
  { key: "ABSENT", label: "Absent", badge: "bg-red-500/15 text-red-400" },
  { key: "HALF_DAY", label: "Half Day", badge: "bg-yellow-500/15 text-yellow-400" },
  { key: "EARLY_EXIT", label: "Early Exit", badge: "bg-orange-500/10 text-orange-300" },
  { key: "OVERTIME", label: "Overtime", badge: "bg-green-500/25 text-green-300" },
  { key: "LEAVE", label: "Leave", badge: "bg-sky-500/15 text-sky-400" },
  { key: "HOLIDAY", label: "Holiday", badge: "bg-purple-500/15 text-purple-400" },
  { key: "WEEKLY_OFF", label: "Weekly Off", badge: "bg-slate-700/40 text-slate-300" },
];

// how the check-in was recorded (SRS methods)
export const SOURCES = {
  WEB: "Web",
  MOBILE: "Mobile",
  MANUAL: "Manual HR entry",
  BIOMETRIC: "Biometric",
  API: "API",
};

// ---------- date / time helpers ----------
const pad = (n) => String(n).padStart(2, "0");

export const toISODate = (d) =>
  `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;

export const addDays = (d, n) => {
  const x = new Date(d);
  x.setDate(x.getDate() + n);
  return x;
};

// default range = 1st of this month .. today
export const defaultRange = () => {
  const t = new Date();
  return { from: toISODate(new Date(t.getFullYear(), t.getMonth(), 1)), to: toISODate(t) };
};

export const daysBetween = (from, to) =>
  Math.round((new Date(to) - new Date(from)) / 86400000) + 1;

// anything -> "HH:mm"   ("09:05:00", "2026-10-10T09:05:00", [9, 5])
const toHHMM = (t) => {
  if (!t) return "";
  if (Array.isArray(t)) return `${pad(t[0] ?? 0)}:${pad(t[1] ?? 0)}`;
  const m = /(\d{2}):(\d{2})/.exec(String(t));
  return m ? `${m[1]}:${m[2]}` : "";
};

const toMin = (hhmm) => {
  const [h, m] = hhmm.split(":").map(Number);
  return h * 60 + m;
};

// "18:05" -> "06:05 PM"
export const formatTime12 = (hhmm) => {
  if (!hhmm) return "";
  const [h, m] = hhmm.split(":").map(Number);
  return `${pad(h % 12 || 12)}:${pad(m)} ${h >= 12 ? "PM" : "AM"}`;
};

// 545 -> "9h 5m"
export const formatMinutes = (mins) =>
  mins === null || mins === undefined ? "-" : `${Math.floor(mins / 60)}h ${mins % 60}m`;

// "2026-10-10" -> "Sat, 10 Oct 2026"
export const formatDate = (iso) =>
  new Date(`${iso}T00:00:00`).toLocaleDateString("en-IN", {
    weekday: "short",
    day: "2-digit",
    month: "short",
    year: "numeric",
  });

// ---------- API record -> the shape the page uses ----------
const normalizeStatus = (s) => String(s || "").trim().toUpperCase().replace(/[\s-]+/g, "_");

// Naresh sends  status  plus  isLate / isEarlyExit  flags
const statusOf = (r) => {
  const status = normalizeStatus(r.status);
  if (status === "PRESENT" && r.isLate) return "LATE";
  if (status === "PRESENT" && r.isEarlyExit) return "EARLY_EXIT";
  return status;
};

const normalize = (r) => {
  const checkIn = toHHMM(r.checkIn ?? r.checkInTime);
  const checkOut = toHHMM(r.checkOut ?? r.checkOutTime);

  let minutes = r.workingMinutes ?? null;
  if (minutes === null && r.workingHours !== undefined && r.workingHours !== null) {
    minutes = Math.round(Number(r.workingHours) * 60);
  }
  if ((minutes === null || Number.isNaN(minutes)) && checkIn && checkOut) {
    const diff = toMin(checkOut) - toMin(checkIn);
    const gross = diff >= 0 ? diff : diff + 24 * 60;
    const breaks = Number(r.totalBreakMinutes ?? r.breakMinutes ?? 0) || 0;
    minutes = Math.max(0, gross - breaks); // active hours = time at work minus breaks
  }

  const emp = r.employee || {};
  const dept = r.departmentName ?? r.department ?? emp.department;

  return {
    id: r.id ?? `${r.employeeId ?? emp.id}-${r.date}`,
    employeeId: r.employeeId ?? emp.id,
    employeeName:
      r.employeeName ||
      emp.fullName ||
      `${emp.firstName || r.firstName || ""} ${emp.lastName || r.lastName || ""}`.trim() ||
      "Unknown",
    employeeCode: r.employeeCode || emp.employeeCode || "",
    department: (typeof dept === "string" ? dept : dept?.name) || "-",
    date: String(r.date || r.attendanceDate || "").slice(0, 10),
    checkIn,
    checkOut,
    status: statusOf(r),
    workingMinutes: minutes === undefined || Number.isNaN(minutes) ? null : minutes,
    lateMinutes: r.lateMinutes ?? null,
    breakMinutes: r.totalBreakMinutes ?? r.breakMinutes ?? null,
    source: String(r.method || r.source || "").toUpperCase(),
  };
};

// ---------- API call ----------
// GET /api/v1/attendance/history?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD
// (department, status and search are filtered in the browser by the page)
export const getAttendance = async ({ from, to }) => {
  const query = new URLSearchParams({ startDate: from, endDate: to }).toString();
  const data = await request(`${ENDPOINTS.attendanceHistory}?${query}`);
  const list = Array.isArray(data) ? data : data?.records || data?.content || [];
  return list.map(normalize);
};


// ---------- T-8 Employee self-service attendance widget ----------
// These three routes come from Tintu's frontend implementation and MUST be
// confirmed with Naresh against the Spring Boot controller before use.
export const getTodayAttendance = (employeeId) =>
  request(ENDPOINTS.attendanceToday(employeeId));

// ---------- T-02 / T-03  Secure check-in + breaks ----------
// Backend (Varma): POST /api/v1/attendance/check-in  (geofence, Wi-Fi, selfie, deviceId binding)
//                  POST /api/v1/attendance/break/start | /break/end   (409 when a break is already open)
//                  GET  /api/v1/attendance/today/{id}  -> { checkedIn, checkedOut, checkInTime, checkOutTime, status,
//                                                         breaks[], onBreak, totalBreakMinutes, boundDeviceId }
// A web browser cannot read the Wi-Fi name / BSSID, so the Wi-Fi rule is enforced by the server (it answers with a
// message that contains "Wi-Fi") and the widget shows that message. Latitude/longitude come from the browser.
export const getDeviceId = () => {
  try {
    let id = localStorage.getItem("hrms-device-id");
    if (!id) {
      id = (crypto.randomUUID && crypto.randomUUID()) || String(Date.now());
      localStorage.setItem("hrms-device-id", id);
    }
    return id;
  } catch {
    return undefined;
  }
};

// Old helper kept (other pages may import it): resolves {} when permission is denied.
export const getBrowserLocation = () =>
  new Promise((resolve) => {
    if (typeof navigator === "undefined" || !navigator.geolocation) return resolve({});
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ latitude: p.coords.latitude, longitude: p.coords.longitude }),
      () => resolve({}),
      { enableHighAccuracy: true, timeout: 8000 }
    );
  });

// New helper for check-in: REJECTS with a clear message so the widget can block the check-in.
export const requireBrowserLocation = () =>
  new Promise((resolve, reject) => {
    if (typeof navigator === "undefined" || !navigator.geolocation) {
      return reject(new Error("This browser cannot share your location, so you cannot check in from it."));
    }
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ latitude: p.coords.latitude, longitude: p.coords.longitude, accuracy: p.coords.accuracy }),
      (err) =>
        reject(
          new Error(
            err.code === 1
              ? "Location permission is denied. Allow location in your browser settings to check in."
              : "Could not read your location. Move to an open area and try again."
          )
        ),
      { enableHighAccuracy: true, timeout: 10000, maximumAge: 0 }
    );
  });

// selfie = a File/Blob (JPEG). Sent as multipart/form-data: employeeId, latitude, longitude, deviceId, selfie.
// (If Varma's final contract uses other field names, change ONLY this function.)
export const checkIn = async (employeeId, { selfie, latitude, longitude } = {}) => {
  const form = new FormData();
  form.append("employeeId", String(Number(employeeId)));
  if (latitude !== undefined) form.append("latitude", String(latitude));
  if (longitude !== undefined) form.append("longitude", String(longitude));
  const device = getDeviceId();
  if (device) form.append("deviceId", device);
  if (selfie) form.append("selfie", selfie, "selfie.jpg");
  return request(ENDPOINTS.attendanceCheckIn, { method: "POST", body: form });
};

export const checkOut = (employeeId) =>
  request(ENDPOINTS.attendanceCheckOut, {
    method: "POST",
    body: JSON.stringify({ employeeId: Number(employeeId) }),
  });

// 409 = a break is already open (start) / no open break (end)
export const startBreak = (employeeId) =>
  request("/api/v1/attendance/break/start", {
    method: "POST",
    body: JSON.stringify({ employeeId: Number(employeeId) }),
  });

export const endBreak = (employeeId) =>
  request("/api/v1/attendance/break/end", {
    method: "POST",
    body: JSON.stringify({ employeeId: Number(employeeId) }),
  });
