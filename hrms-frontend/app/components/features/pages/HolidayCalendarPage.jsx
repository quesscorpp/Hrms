"use client";

import { useEffect, useMemo, useState } from "react";
import Alert from "../Alert.jsx";
import { getHolidays, normalizeHolidays } from "../../../../services/features/holidayService.js";
import { callApi } from "../../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../../services/features/utils/getErrorMessage.js";

const DAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
const key = (y, m, d) => `${y}-${String(m + 1).padStart(2, "0")}-${String(d).padStart(2, "0")}`;

export default function HolidayCalendarPage() {
  const now = new Date();
  const [cur, setCur] = useState(new Date(now.getFullYear(), now.getMonth(), 1));
  const [holidays, setHolidays] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const year = cur.getFullYear();
  const month = cur.getMonth();

  // the API is asked for one year at a time, so it only reloads when the year changes
  useEffect(() => {
    let alive = true;
    (async () => {
      setLoading(true);
      setError("");
      const r = await callApi(() => getHolidays(year));
      if (!alive) return;
      if (r.ok) setHolidays(normalizeHolidays(r.data));
      else { setHolidays([]); setError(getErrorMessage(r)); }
      setLoading(false);
    })();
    return () => { alive = false; };
  }, [year]);

  const map = useMemo(() => Object.fromEntries(holidays.map((h) => [h.date, h])), [holidays]);
  const first = new Date(year, month, 1).getDay();
  const total = new Date(year, month + 1, 0).getDate();
  const cells = [...Array(first).fill(null), ...Array.from({ length: total }, (_, i) => i + 1)];
  const inMonth = holidays.filter((h) => h.date.startsWith(key(year, month, 1).slice(0, 7)));
  const todayKey = key(now.getFullYear(), now.getMonth(), now.getDate());

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-100">Holiday Calendar</h1>
        <p className="mt-1 text-sm text-slate-400">Company holidays for the year.</p>
      </div>
      <Alert type="error" message={error} />

      <div className="rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
        <div className="mb-4 flex items-center justify-between">
          <button onClick={() => setCur(new Date(year, month - 1, 1))} className="rounded-lg bg-slate-800 px-4 py-2 text-sm hover:bg-white/10" aria-label="Previous month">‹</button>
          <h2 className="font-semibold text-slate-100">{cur.toLocaleString("default", { month: "long", year: "numeric" })}</h2>
          <button onClick={() => setCur(new Date(year, month + 1, 1))} className="rounded-lg bg-slate-800 px-4 py-2 text-sm hover:bg-white/10" aria-label="Next month">›</button>
        </div>

        <div className="grid grid-cols-7 gap-1.5 sm:gap-2">
          {DAYS.map((d) => <div key={d} className="text-center text-xs text-slate-400">{d}</div>)}
          {cells.map((d, i) => {
            if (!d) return <div key={i} />;
            const k = key(year, month, d);
            const hol = map[k];
            const name = hol?.name;
            return (
              // T-08: light blue holiday cell + hover tooltip (name and occasion)
              <div key={i} title={hol ? `${hol.name}${hol.occasion ? " - " + hol.occasion : ""}` : ""}
                className={`group relative flex min-h-14 flex-col rounded-lg border p-1.5 text-xs sm:min-h-20 sm:text-sm ${
                  name ? "border-sky-300/60 bg-sky-300/20" : "border-white/10 bg-[#0b1020]"} ${k === todayKey ? "ring-2 ring-sky-500" : ""}`}>
                <span className="text-slate-200">{d}</span>
                {name && <span className="mt-auto hidden truncate text-[11px] text-sky-200 sm:block">{name}</span>}
                {hol && (
                  <div className="pointer-events-none absolute bottom-full left-1/2 z-10 mb-1 hidden w-max max-w-48 -translate-x-1/2 rounded-lg bg-slate-950 px-3 py-2 text-xs text-slate-100 shadow-lg ring-1 ring-white/10 group-hover:block">
                    <p className="font-semibold">{hol.name}</p>
                    {hol.occasion && <p className="text-slate-400">{hol.occasion}</p>}
                  </div>
                )}
              </div>
            );
          })}
        </div>
        <p className="mt-3 flex items-center gap-2 text-xs text-slate-400">
          <span className="inline-block h-3 w-3 rounded-full bg-sky-300" /> Company holiday
        </p>
      </div>

      <div className="rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
        <h2 className="mb-3 font-semibold text-slate-100">Holidays this month</h2>
        {loading ? <p className="text-sm text-slate-400">Loading...</p>
          : inMonth.length === 0 ? <p className="text-sm text-slate-400">No holidays this month.</p>
          : inMonth.map((h) => (
            <div key={h.id} className="flex justify-between border-b border-white/5 py-2 text-sm last:border-0">
              <span className="text-slate-200">{h.name}</span>
              <span className="text-slate-400">{new Date(h.date + "T00:00:00").toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "short" })}</span>
            </div>
          ))}
      </div>
    </div>
  );
}
