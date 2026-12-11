"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Clock3, LogIn, LogOut, RefreshCw } from "lucide-react";
import Alert from "./common/Alert";
import Button from "./common/Button";
import StatusBadge from "./common/StatusBadge";
import {
  checkIn,
  checkOut,
  formatMinutes,
  getTodayAttendance,
} from "@/services/attendanceService";

/**
 * T-8 Employee Check-In / Check-Out widget.
 * Uses Srilekha's shared Fetch API service and approved dark HRMS styles.
 * Pass employeeId from the authenticated user where available.
 * The backend response is expected to expose checkedIn, checkedOut,
 * checkInTime, checkOutTime, status and optionally workingMinutes.
 */
export default function AttendanceWidget({ employeeId: suppliedEmployeeId = "" }) {
  const [employeeId, setEmployeeId] = useState(
    suppliedEmployeeId ? String(suppliedEmployeeId) : ""
  );
  const [today, setToday] = useState(null);
  const [now, setNow] = useState(() => new Date());
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState({ type: "", message: "" });
  const busy = useRef(false);
  const [pending, setPending] = useState(""); // "in" | "out" while a request is running

  // Browser storage is read only after mount; this avoids SSR localStorage errors.
  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      if (suppliedEmployeeId) {
        setEmployeeId(String(suppliedEmployeeId));
        return;
      }
      try {
        const user = JSON.parse(localStorage.getItem("user") || "{}");
        const id = user.employeeId ?? user.employee?.id ?? "";
        if (id !== "") setEmployeeId(String(id));
        // no stored-id fallback: an old id left in the browser caused "Employee not found"
      } catch {
        setError("Could not read the logged-in employee details. Please log in again.");
      }
    });
  }, [suppliedEmployeeId]);

  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  // const loadToday = useCallback(async () => {
  //   if (!employeeId) return;
  //   setLoading(true);
  //   setError("");
  //   try {
  //     const data = await getTodayAttendance(employeeId);
  //     setToday(data || {});
  //   } catch (err) {
  //     setToday(null);
  //     setError(err.message || "Could not load today's attendance.");
  //   } finally {
  //     setLoading(false);
  //   }
  // }, [employeeId]);
  const loadToday = useCallback(async () => {
  if (!employeeId) {
    setToday(null);
    setLoading(false);
    return;
  }

  setLoading(true);
  setError("");

  try {
    const data = await getTodayAttendance(employeeId);
    setToday(data || {});
  } catch (err) {
    setToday(null);
    setError(err.message || "Could not load today's attendance.");
  } finally {
    setLoading(false);
  }
}, [employeeId]);

  // useEffect(() => {
  //   if (employeeId) loadToday();
  // }, [employeeId, loadToday]);
useEffect(() => {
  // deferred one tick: React warns about setState called directly in an effect body
  queueMicrotask(() => {
    if (!employeeId) {
      setToday(null);
      setLoading(false);
      return;
    }

    setLoading(true);
    loadToday();
  });
}, [employeeId, loadToday]);
  const checkedIn = Boolean(today?.checkedIn || today?.checkInTime || today?.checkIn);
  const checkedOut = Boolean(today?.checkedOut || today?.checkOutTime || today?.checkOut);
  const completed = checkedIn && checkedOut;
  // T-38 button rules:
  //   Check In  : only before the first check-in of the day
  //   Check Out : only after check-in and before check-out
  const canCheckIn = !loading && Boolean(today) && !submitting && !checkedIn;
  const canCheckOut = !loading && Boolean(today) && !submitting && checkedIn && !checkedOut;
  const hint = completed
    ? "You have checked in and out for today. See you tomorrow!"
    : checkedIn
      ? "You are checked in. Press Check Out when you leave."
      : "Press Check In to start your day.";

  const handleAttendance = async (kind) => {
    const isClockIn = kind === "in";
    if (busy.current || !employeeId || !today || completed) return;
    if (isClockIn ? checkedIn : !checkedIn) return; // wrong button for the current state
    busy.current = true;
    setPending(kind);
    setSubmitting(true);
    setNotice({ type: "", message: "" });
    try {
      const result = isClockIn ? await checkIn(employeeId) : await checkOut(employeeId);
      await loadToday();
      const recordedTime = isClockIn
        ? result?.checkInTime || result?.time
        : result?.checkOutTime || result?.time;
      setNotice({
        type: "success",
        message: `${isClockIn ? "Checked in" : "Checked out"} successfully${recordedTime ? ` at ${recordedTime}` : ""}.`,
      });
    } catch (err) {
      setNotice({ type: "error", message: err.message || "Attendance action failed." });
      // Reload to synchronize UI if backend reports a duplicate or conflict.
      await loadToday();
    } finally {
      setSubmitting(false);
      setPending("");
      busy.current = false;
    }
  };

  return (
    <section className="mb-8 rounded-2xl border border-white/10 bg-white/5 p-5 sm:p-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="flex items-center gap-2">
            <span className="flex h-10 w-10 items-center justify-center rounded-xl bg-sky-500/15 text-sky-400">
              <Clock3 size={20} />
            </span>
            <div>
              <h2 className="font-semibold text-slate-100">My Attendance</h2>
              <p className="text-xs text-slate-400">{now.toLocaleDateString("en-IN", { weekday: "long", day: "2-digit", month: "long", year: "numeric" })}</p>
            </div>
          </div>
        </div>
        <p className="text-2xl font-semibold tabular-nums text-slate-100 sm:text-3xl">
          {now.toLocaleTimeString("en-IN")}
        </p>
      </div>

      <div className="mt-4">
        <Alert type={notice.type || "info"} message={notice.message} />
      </div>

      {!employeeId ? (
        // The id always comes from the login. Nobody types it, so nobody can clock in as another person.
        <p className="mt-4 rounded-xl bg-yellow-500/10 p-4 text-sm text-yellow-300">
          Your login is not linked to an employee record, so you cannot check in yet. Ask HR to create your employee
          record with the same email as your login, then log in again.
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
              <div className="mt-2"><StatusBadge status={today?.status || (completed ? "COMPLETED" : checkedIn ? "PRESENT" : "PENDING")} /></div>
            </div>
          </div>
          {today?.workingMinutes !== undefined && today?.workingMinutes !== null && (
            <p className="mt-3 text-sm text-slate-400">Working time today: <span className="font-semibold text-slate-200">{formatMinutes(today.workingMinutes)}</span></p>
          )}
          <div className="mt-5 flex flex-wrap items-center gap-3">
            <Button onClick={() => handleAttendance("in")} loading={pending === "in"} disabled={!canCheckIn}
              variant="success" className="min-w-36">
              <LogIn size={16} /> Check In
            </Button>
            <Button onClick={() => handleAttendance("out")} loading={pending === "out"} disabled={!canCheckOut}
              variant="danger" className="min-w-36">
              <LogOut size={16} /> Check Out
            </Button>
            <Button variant="secondary" onClick={loadToday} disabled={loading || submitting}>
              <RefreshCw size={15} /> {loading ? "Refreshing..." : "Refresh"}
            </Button>
            <span className="text-xs text-slate-500">Employee ID: {employeeId}</span>
          </div>
          <p className="mt-3 text-xs text-slate-400">{hint}</p>
        </>
      )}
    </section>
  );
}
