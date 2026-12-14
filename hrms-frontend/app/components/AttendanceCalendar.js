"use client";

// S-40  HR attendance calendar. One box per day, colour = what happened that day:
//   green  = everyone present        orange = someone late / early exit
//   red    = someone absent          blue   = leave        purple = holiday
//   grey   = weekly off / no data
// Click a day to see who was present, late, absent...
import { useState } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { STATUSES, toISODate, formatDate } from "@/services/attendanceService";

const WEEK = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];

const LEGEND = [
  { label: "All present", cls: "bg-green-500/25 border-green-500/40" },
  { label: "Late / early exit", cls: "bg-orange-500/25 border-orange-500/40" },
  { label: "Absent", cls: "bg-red-500/25 border-red-500/40" },
  { label: "Leave", cls: "bg-sky-500/25 border-sky-500/40" },
  { label: "Holiday", cls: "bg-purple-500/25 border-purple-500/40" },
  { label: "Weekly off / no data", cls: "bg-slate-700/30 border-white/10" },
];

const dayClass = (list) => {
  if (!list || list.length === 0) return "bg-slate-700/30 border-white/10";
  const has = (...k) => list.some((r) => k.includes(r.status));
  if (has("ABSENT")) return "bg-red-500/25 border-red-500/40";
  if (has("LATE", "EARLY_EXIT", "HALF_DAY")) return "bg-orange-500/25 border-orange-500/40";
  if (has("PRESENT", "OVERTIME")) return "bg-green-500/25 border-green-500/40";
  if (has("LEAVE")) return "bg-sky-500/25 border-sky-500/40";
  if (has("HOLIDAY")) return "bg-purple-500/25 border-purple-500/40";
  return "bg-slate-700/30 border-white/10";
};

const badgeOf = (key) => STATUSES.find((s) => s.key === key);

// month = "YYYY-MM"  |  records = normalized attendance records  |  onMonth("YYYY-MM")
export default function AttendanceCalendar({ month, records, loading, onMonth }) {
  const [picked, setPicked] = useState("");

  const [y, m] = month.split("-").map(Number);
  const first = new Date(y, m - 1, 1);
  const daysInMonth = new Date(y, m, 0).getDate();
  const lead = first.getDay();

  const byDate = {};
  for (const r of records) (byDate[r.date] ||= []).push(r);

  const shift = (n) => {
    const d = new Date(y, m - 1 + n, 1);
    setPicked("");
    onMonth(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`);
  };

  const cells = [
    ...Array.from({ length: lead }, () => null),
    ...Array.from({ length: daysInMonth }, (_, i) => toISODate(new Date(y, m - 1, i + 1))),
  ];

  const todayIso = toISODate(new Date());
  const detail = picked ? byDate[picked] || [] : [];

  return (
    <div className="mx-auto w-full max-w-xl rounded-2xl border border-white/10 bg-white/5 p-3 sm:p-4">
      <div className="mb-3 flex items-center justify-between">
        <button onClick={() => shift(-1)} className="rounded-full p-2 text-slate-300 hover:bg-white/10" aria-label="Previous month">
          <ChevronLeft size={18} />
        </button>
        <h3 className="text-base font-semibold text-slate-100">
          {first.toLocaleDateString("en-IN", { month: "long", year: "numeric" })}
          {loading && <span className="ml-2 text-xs font-normal text-slate-500">loading...</span>}
        </h3>
        <button onClick={() => shift(1)} className="rounded-full p-2 text-slate-300 hover:bg-white/10" aria-label="Next month">
          <ChevronRight size={18} />
        </button>
      </div>

      <div className="grid grid-cols-7 gap-1.5 text-center text-[11px] text-slate-500 sm:gap-2">
        {WEEK.map((d) => <div key={d}>{d}</div>)}
      </div>

      <div className="mt-1.5 grid grid-cols-7 gap-1.5 sm:gap-2">
        {cells.map((iso, i) =>
          iso === null ? (
            <div key={`b${i}`} />
          ) : (
            <button
              key={iso}
              onClick={() => setPicked(iso === picked ? "" : iso)}
              className={`flex h-10 flex-col items-center justify-center rounded-md border text-xs leading-tight transition hover:brightness-125 sm:h-11 ${dayClass(byDate[iso])} ${
                iso === picked ? "ring-2 ring-sky-400" : ""
              } ${iso === todayIso ? "font-bold text-white" : "text-slate-200"}`}
            >
              {Number(iso.slice(8))}
              {byDate[iso] && <span className="text-[10px] text-slate-400">{byDate[iso].length}</span>}
            </button>
          )
        )}
      </div>

      <div className="mt-4 flex flex-wrap gap-x-4 gap-y-2 text-[11px] text-slate-400">
        {LEGEND.map((l) => (
          <span key={l.label} className="flex items-center gap-1.5">
            <span className={`h-3 w-3 rounded border ${l.cls}`} /> {l.label}
          </span>
        ))}
      </div>

      {picked && (
        <div className="mt-5 border-t border-white/10 pt-4">
          <p className="mb-2 text-sm font-medium text-slate-100">{formatDate(picked)}</p>
          {detail.length === 0 ? (
            <p className="text-sm text-slate-400">No attendance records for this day.</p>
          ) : (
            <ul className="max-h-64 space-y-1.5 overflow-y-auto text-sm">
              {detail.map((r) => (
                <li key={r.id} className="flex items-center justify-between gap-3 rounded-lg bg-slate-900/40 px-3 py-2">
                  <span className="text-slate-200">{r.employeeName}{r.employeeCode && <span className="ml-2 text-xs text-slate-500">{r.employeeCode}</span>}</span>
                  <span className={`rounded-full px-2.5 py-0.5 text-[11px] font-medium ${badgeOf(r.status)?.badge || "bg-slate-700/40 text-slate-300"}`}>
                    {badgeOf(r.status)?.label || r.status || "-"}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}
