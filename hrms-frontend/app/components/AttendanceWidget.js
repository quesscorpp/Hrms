"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Camera, Clock3, Coffee, LogOut, Play, RefreshCw } from "lucide-react";
import Alert from "./common/Alert";
import Button from "./common/Button";
import StatusBadge from "./common/StatusBadge";
import SelfieCapture from "./SelfieCapture";
import { useToast } from "./features/ToastProvider.jsx";
import {
  checkIn,
  checkOut,
  endBreak,
  formatMinutes,
  getDeviceId,
  getTodayAttendance,
  requireBrowserLocation,
  startBreak,
} from "@/services/attendanceService";

/**
 * T-02  Secure multi-factor check-in
 *   1. device binding  : blocked when /today says boundDeviceId is a different device
 *   2. permissions     : location (GPS) and camera must be allowed, otherwise the check-in is blocked
 *   3. liveness selfie : taken with the front camera, sent with the check-in
 *   4. server checks   : geofence / Wi-Fi / device / selfie. The server answers with a message that contains
 *                        "outside", "Wi-Fi", "device" or "selfie"; it is shown as a clear error toast.
 * T-03  Break-in / break-out + live "Active Working Hours"
 *   - the timer counts (check-in -> now) minus breaks, and STOPS while a break is open
 *   - Start Break is disabled during a break, End Break is disabled when there is none (no overlapping breaks)
 *   - only the small <WorkTimer> re-renders every second, so the page never lags
 */

// ---------- helpers ----------
const parseTime = (value, base = new Date()) => {
  if (!value) return null;
  const s = String(value);
  if (/^\d{4}-\d{2}-\d{2}T/.test(s)) {
    const d = new Date(s);
    return Number.isNaN(d.getTime()) ? null : d;
  }
  const m = s.match(/(\d{1,2}):(\d{2})(?::(\d{2}))?\s*(AM|PM)?/i);
  if (!m) return null;
  let h = Number(m[1]);
  if (m[4]) {
    const pm = m[4].toUpperCase() === "PM";
    if (pm && h < 12) h += 12;
    if (!pm && h === 12) h = 0;
  }
  const d = new Date(base);
  d.setHours(h, Number(m[2]), Number(m[3] || 0), 0);
  return d;
};

const breakStart = (b) => b?.startTime ?? b?.start ?? b?.breakStart ?? b?.startedAt ?? b?.breakStartTime;
const breakEnd = (b) => b?.endTime ?? b?.end ?? b?.breakEnd ?? b?.endedAt ?? b?.breakEndTime;

const breaksOf = (today) => (Array.isArray(today?.breaks) ? today.breaks : []);
const isOnBreak = (today) => (typeof today?.onBreak === "boolean" ? today.onBreak : breaksOf(today).some((b) => breakStart(b) && !breakEnd(b)));

// seconds of work so far = (end - checkIn) - all breaks. While a break is open its end is "now", so the result stays frozen.
export const workedSeconds = (today, now) => {
  if (!today) return 0;
  const checkedOut = Boolean(today.checkedOut || today.checkOutTime);
  if (checkedOut && Number(today.workingMinutes) > 0) return Number(today.workingMinutes) * 60;
  const start = parseTime(today.checkInTime || today.checkIn, now);
  if (!start) return 0;
  const end = checkedOut ? parseTime(today.checkOutTime || today.checkOut, now) || now : now;
  let breakSec = 0;
  const list = breaksOf(today);
  let usedList = false;
  for (const b of list) {
    const bs = parseTime(breakStart(b), now);
    if (!bs) continue;
    usedList = true;
    const be = parseTime(breakEnd(b), now) || end;
    breakSec += Math.max(0, (be - bs) / 1000);
  }
  if (!usedList) breakSec = Number(today.totalBreakMinutes || 0) * 60;
  return Math.max(0, Math.floor((end - start) / 1000 - breakSec));
};

const openBreakSeconds = (today, now) => {
  const open = breaksOf(today).find((b) => breakStart(b) && !breakEnd(b));
  const bs = open ? parseTime(breakStart(open), now) : null;
  return bs ? Math.max(0, Math.floor((now - bs) / 1000)) : 0;
};

const hms = (sec) => {
  const s = Math.max(0, Math.floor(sec));
  const p = (n) => String(n).padStart(2, "0");
  return `${p(Math.floor(s / 3600))}:${p(Math.floor((s % 3600) / 60))}:${p(s % 60)}`;
};

// server message -> short title for the toast
const failureTitle = (msg = "") => {
  const m = msg.toLowerCase();
  if (m.includes("selfie")) return "Selfie problem";
  if (m.includes("wi-fi") || m.includes("wifi")) return "Wi-Fi check failed";
  if (m.includes("outside")) return "You are outside the office area";
  if (m.includes("device")) return "Device not allowed";
  return "Check-in failed";
};

// "denied" when the browser already knows the user blocked it (not every browser supports this query)
const permissionState = async (name) => {
  try {
    if (!navigator.permissions?.query) return "unknown";
    return (await navigator.permissions.query({ name })).state;
  } catch {
    return "unknown";
  }
};

// ---------- timers (own components: only these re-render every second) ----------
function LiveClock() {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    const t = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(t);
  }, []);
  return (
    <div className="sm:text-right">
      <p className="text-2xl font-semibold tabular-nums text-slate-100 sm:text-3xl" aria-label="Current time">{now.toLocaleTimeString("en-IN")}</p>
      <p className="text-xs text-slate-400">{now.toLocaleDateString("en-IN", { weekday: "long", day: "2-digit", month: "long", year: "numeric" })}</p>
    </div>
  );
}

function WorkTimer({ today, running }) {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    queueMicrotask(() => setNow(new Date()));
    if (!running) return undefined;
    const t = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(t);
  }, [running, today]);
  const onBreak = isOnBreak(today);
  return (
    <div className="mt-5 rounded-xl border border-white/10 bg-slate-900/50 p-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="text-xs uppercase tracking-wide text-slate-500">Active working hours</p>
          {/* role=timer is not announced every second; the label below changes only when the state changes */}
          <p role="timer" aria-live="off" className={`mt-1 text-3xl font-bold tabular-nums ${onBreak ? "text-orange-300" : "text-slate-100"}`}>
            {hms(workedSeconds(today, now))}
          </p>
        </div>
        <div className="text-right text-sm">
          {onBreak ? (
            <p className="font-semibold text-orange-300" role="status">On break · {hms(openBreakSeconds(today, now))} (timer paused)</p>
          ) : running ? (
            <p className="text-green-300" role="status">Working</p>
          ) : (
            <p className="text-slate-400">Stopped</p>
          )}
          <p className="text-xs text-slate-400">Breaks today: {formatMinutes(Number(today?.totalBreakMinutes || 0))}</p>
        </div>
      </div>
    </div>
  );
}

// ---------- widget ----------
export default function AttendanceWidget({ employeeId: suppliedEmployeeId = "" }) {
  const toast = useToast();
  const [employeeId, setEmployeeId] = useState(suppliedEmployeeId ? String(suppliedEmployeeId) : "");
  const [isSuperAdmin, setIsSuperAdmin] = useState(false);
  const [today, setToday] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState({ type: "", message: "" });
  const [pending, setPending] = useState(""); // "in" | "out" | "break-start" | "break-end"
  const [showSelfie, setShowSelfie] = useState(false);
  const busy = useRef(false);

  // read the logged-in employee after mount (no localStorage during SSR)
  useEffect(() => {
    queueMicrotask(() => {
      if (suppliedEmployeeId) return setEmployeeId(String(suppliedEmployeeId));
      try {
        const user = JSON.parse(localStorage.getItem("user") || "{}");
        const roleName = user.role && typeof user.role === "object" ? user.role.name : user.role;
        setIsSuperAdmin(roleName === "SUPER_ADMIN");
        const id = user.employeeId ?? user.employee?.id ?? "";
        if (id !== "") setEmployeeId(String(id));
      } catch {
        setError("Could not read the logged-in employee details. Please log in again.");
      }
    });
  }, [suppliedEmployeeId]);

  const loadToday = useCallback(async () => {
    if (!employeeId) {
      setToday(null);
      setLoading(false);
      return null;
    }
    setLoading(true);
    setError("");
    try {
      const data = (await getTodayAttendance(employeeId)) || {};
      setToday(data);
      return data;
    } catch (err) {
      setToday(null);
      setError(err.message || "Could not load today's attendance.");
      return null;
    } finally {
      setLoading(false);
    }
  }, [employeeId]);

  useEffect(() => {
    queueMicrotask(loadToday);
  }, [loadToday]);

  const checkedIn = Boolean(today?.checkedIn || today?.checkInTime || today?.checkIn);
  const checkedOut = Boolean(today?.checkedOut || today?.checkOutTime || today?.checkOut);
  const completed = checkedIn && checkedOut;
  const working = checkedIn && !checkedOut;
  const onBreak = working && isOnBreak(today);
  const idle = !loading && Boolean(today) && !pending;

  const canCheckIn = idle && !checkedIn;
  const canCheckOut = idle && working && !onBreak; // end the break first
  const canStartBreak = idle && working && !onBreak; // no overlapping breaks
  const canEndBreak = idle && working && onBreak;

  const fail = (message, title) => {
    setNotice({ type: "error", message });
    toast.error(title ? `${title}: ${message}` : message);
  };

  // ---- step 1: device binding + permissions, then open the selfie camera ----
  const beginCheckIn = async () => {
    if (busy.current || !canCheckIn) return;
    busy.current = true; // locked from the very first click: rapid clicks cannot start extra attempts
    try {
      setNotice({ type: "", message: "" });

      const bound = today?.boundDeviceId;
      if (bound && bound !== getDeviceId()) {
        return fail("This device is not registered for your account. Use your own device or ask HR to reset your device.", "Device not allowed");
      }
      const [geo, cam] = await Promise.all([permissionState("geolocation"), permissionState("camera")]);
      if (geo === "denied") return fail("Location permission is blocked. Allow location in your browser settings, then try again.", "Permission needed");
      if (cam === "denied") return fail("Camera permission is blocked. Allow the camera in your browser settings, then try again.", "Permission needed");

      setShowSelfie(true);
    } finally {
      busy.current = false; // released so step 2 (submitCheckIn) can run
    }
  };

  // ---- step 2: selfie taken -> read GPS -> send ----
  const submitCheckIn = async (selfie) => {
    setShowSelfie(false);
    if (busy.current) return;
    busy.current = true;
    setPending("in");
    try {
      const where = await requireBrowserLocation(); // rejects when location is denied: the check-in is NOT sent
      const result = await checkIn(employeeId, { selfie, latitude: where.latitude, longitude: where.longitude });
      await loadToday();
      const t = result?.checkInTime || result?.time;
      setNotice({ type: "success", message: `Checked in successfully${t ? ` at ${t}` : ""}.` });
      toast.success("Checked in successfully");
    } catch (err) {
      const msg = err.message || "Check-in failed.";
      fail(msg, failureTitle(msg));
      await loadToday();
    } finally {
      setPending("");
      busy.current = false;
    }
  };

  const run = async (kind, action, okText) => {
    if (busy.current) return;
    busy.current = true;
    setPending(kind);
    setNotice({ type: "", message: "" });
    try {
      await action(employeeId);
      await loadToday();
      setNotice({ type: "success", message: okText });
      toast.success(okText);
    } catch (err) {
      // 409 (break already open / none open) and similar: show the server text and re-sync the screen
      fail(err.message || "That action failed.");
      await loadToday();
    } finally {
      setPending("");
      busy.current = false;
    }
  };

  const hint = completed
    ? "You have checked in and out for today. See you tomorrow!"
    : onBreak
      ? "You are on a break. The timer is paused. Press End Break to continue."
      : working
        ? "You are checked in. Use Start Break for a break and Check Out when you leave."
        : "Press Check In. You will be asked for a quick selfie and your location.";

  return (
    <section className="mb-8 rounded-2xl border border-white/10 bg-white/5 p-5 sm:p-6" aria-label="My attendance">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-center gap-2">
          <span className="flex h-10 w-10 items-center justify-center rounded-xl bg-sky-500/15 text-sky-400"><Clock3 size={20} /></span>
          <h2 className="font-semibold text-slate-100">My Attendance</h2>
        </div>
        <LiveClock />
      </div>

      <div className="mt-4"><Alert type={notice.type || "info"} message={notice.message} /></div>

      {!employeeId && isSuperAdmin ? (
        <p className="mt-4 text-sm text-slate-400">Super Admin accounts do not clock in. Attendance is for employees.</p>
      ) : !employeeId ? (
        <p className="mt-4 rounded-xl bg-yellow-500/10 p-4 text-sm text-yellow-300">
          Your login is not linked to an employee record, so you cannot check in yet. Ask HR to create your employee record with the same email as your login, then log in again.
        </p>
      ) : (
        <>
          {error && <div className="mt-4"><Alert type="error" message={error} /></div>}

          <div className="mt-5 grid gap-3 sm:grid-cols-3">
            <div className="rounded-xl border border-white/10 bg-slate-900/50 p-4">
              <p className="text-xs uppercase tracking-wide text-slate-500">Clock In</p>
              <p className="mt-1 font-semibold text-slate-100">{today?.checkInTime || today?.checkIn || "—"}</p>
            </div>
            <div className="rounded-xl border border-white/10 bg-slate-900/50 p-4">
              <p className="text-xs uppercase tracking-wide text-slate-500">Clock Out</p>
              <p className="mt-1 font-semibold text-slate-100">{today?.checkOutTime || today?.checkOut || "—"}</p>
            </div>
            <div className="rounded-xl border border-white/10 bg-slate-900/50 p-4">
              <p className="text-xs uppercase tracking-wide text-slate-500">Status</p>
              <div className="mt-2"><StatusBadge status={onBreak ? "EARLY_EXIT" : today?.status || (completed ? "COMPLETED" : checkedIn ? "PRESENT" : "PENDING")} label={onBreak ? "On break" : undefined} /></div>
            </div>
          </div>

          {checkedIn && <WorkTimer today={today} running={working && !onBreak} />}

          <div className="mt-5 grid grid-cols-2 gap-3 sm:flex sm:flex-wrap sm:items-center">
            <Button onClick={beginCheckIn} loading={pending === "in"} disabled={!canCheckIn} variant="success" className="col-span-2 min-w-36 sm:col-span-1">
              <Camera size={16} /> Check In
            </Button>
            <Button onClick={() => run("break-start", startBreak, "Break started. Your timer is paused.")} loading={pending === "break-start"} disabled={!canStartBreak} variant="secondary" className="min-w-32">
              <Coffee size={16} /> Start Break
            </Button>
            <Button onClick={() => run("break-end", endBreak, "Break ended. Your timer is running again.")} loading={pending === "break-end"} disabled={!canEndBreak} variant="primary" className="min-w-32">
              <Play size={16} /> End Break
            </Button>
            <Button onClick={() => run("out", checkOut, "Checked out successfully.")} loading={pending === "out"} disabled={!canCheckOut} variant="danger" className="col-span-2 min-w-36 sm:col-span-1">
              <LogOut size={16} /> Check Out
            </Button>
            <Button variant="secondary" onClick={loadToday} disabled={loading || Boolean(pending)} aria-label="Refresh attendance">
              <RefreshCw size={15} /> {loading ? "Refreshing..." : "Refresh"}
            </Button>
          </div>
          <p className="mt-3 text-xs text-slate-400">{hint}</p>
          <p className="mt-1 text-xs text-slate-500">Employee ID: {employeeId}</p>
        </>
      )}

      {showSelfie && <SelfieCapture onCapture={submitCheckIn} onClose={() => setShowSelfie(false)} />}
    </section>
  );
}
