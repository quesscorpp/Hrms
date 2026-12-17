"use client";

// T-39  My Attendance History: pick a month, see my days, status and hours.
import { useEffect, useMemo, useState } from "react";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import StatusBadge from "../components/common/StatusBadge";
import { readSession } from "@/services/features/utils/useSession";
import { getMyAttendance } from "@/services/essService";
import { toISODate, formatDate, formatTime12, formatMinutes } from "@/services/attendanceService";

const monthNow = () => toISODate(new Date()).slice(0, 7);

export default function MyAttendancePage() {
  const [month, setMonth] = useState(monthNow);
  const [records, setRecords] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    queueMicrotask(async () => {
      if (!active) return;
      setLoading(true);
      setError("");
      const [y, m] = month.split("-").map(Number);
      const last = new Date(y, m, 0);
      const end = last > new Date() ? new Date() : last;
      try {
        const { employeeId } = readSession();
        const data = await getMyAttendance(employeeId, { from: `${month}-01`, to: toISODate(end) });
        if (active) setRecords(data);
      } catch (err) {
        if (active) {
          setRecords([]);
          setError(err.message || "Could not load your attendance");
        }
      }
      if (active) setLoading(false);
    });
    return () => {
      active = false;
    };
  }, [month]);

  const summary = useMemo(() => {
    const c = (...k) => records.filter((r) => k.includes(r.status)).length;
    const mins = records.reduce((s, r) => s + (r.workingMinutes || 0), 0);
    return [
      ["Present", c("PRESENT", "OVERTIME", "LATE", "EARLY_EXIT")],
      ["Late", c("LATE")],
      ["Absent", c("ABSENT")],
      ["Leave", c("LEAVE")],
      ["Total hours", formatMinutes(mins)],
    ];
  }, [records]);

  return (
    <MainLayout>
      <div className="mb-6 flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">My Attendance</h1>
          <p className="mt-3 text-sm text-slate-400">Your check-in, check-out and working hours.</p>
        </div>
        <input aria-label="Month"
          type="month"
          value={month}
          max={monthNow()}
          onChange={(e) => e.target.value && setMonth(e.target.value)}
          className="rounded-xl border border-white/10 bg-slate-900/60 px-4 py-2.5 text-sm text-white outline-none focus:border-sky-500"
        />
      </div>

      {error && <div className="mb-4"><Alert type="error" message={error} /></div>}

      <div className="mb-6 grid grid-cols-2 gap-3 lg:grid-cols-5">
        {summary.map(([label, value]) => (
          <div key={label} className="rounded-2xl border border-white/10 bg-white/5 p-4">
            <p className="text-xs text-slate-400">{label}</p>
            <p className="mt-1 text-2xl font-semibold text-slate-100">{loading ? "..." : value}</p>
          </div>
        ))}
      </div>

      <div className="overflow-x-auto rounded-2xl border border-white/10 bg-white/5">
        <table tabIndex={0} aria-label="My attendance records" className="min-w-full text-left text-sm">
          <thead className="text-xs uppercase text-slate-400">
            <tr>
              <th className="px-4 py-3">Date</th>
              <th className="px-4 py-3">Check-in</th>
              <th className="px-4 py-3">Check-out</th>
              <th className="px-4 py-3">Breaks</th>
              <th className="px-4 py-3">Hours</th>
              <th className="px-4 py-3">Status</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-white/10">
            {loading && <tr><td colSpan={6} className="px-4 py-8 text-center text-slate-400">Loading...</td></tr>}
            {!loading && records.length === 0 && <tr><td colSpan={6} className="px-4 py-8 text-center text-slate-400">No attendance found for this month.</td></tr>}
            {!loading && records.map((r) => (
              <tr key={r.id} className="hover:bg-white/5">
                <td className="whitespace-nowrap px-4 py-3 text-slate-100">{formatDate(r.date)}</td>
                <td className="px-4 py-3 text-slate-300">{formatTime12(r.checkIn) || "-"}</td>
                <td className="px-4 py-3 text-slate-300">{formatTime12(r.checkOut) || "-"}</td>
                <td className="px-4 py-3 text-slate-300">{r.breakMinutes == null ? "-" : formatMinutes(r.breakMinutes)}</td>
                <td className="px-4 py-3 text-slate-300">{formatMinutes(r.workingMinutes)}</td>
                <td className="px-4 py-3"><StatusBadge status={r.status} /></td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </MainLayout>
  );
}
