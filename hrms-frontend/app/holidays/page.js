"use client";

// T-44  Holiday calendar (read only). GET /api/v1/holidays?year=YYYY
import { useEffect, useMemo, useState } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import { getHolidays, isNotReady } from "@/services/essService";

const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
const WEEK = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
const pad = (n) => String(n).padStart(2, "0");

export default function HolidaysPage() {
  const now = new Date();
  const [year, setYear] = useState(now.getFullYear());
  const [month, setMonth] = useState(now.getMonth()); // 0-11
  const [list, setList] = useState([]);
  const [loading, setLoading] = useState(true);
  const [msg, setMsg] = useState({ type: "", text: "" });

  useEffect(() => {
    let active = true;
    queueMicrotask(async () => {
      if (!active) return;
      setLoading(true);
      try {
        const data = await getHolidays(year);
        if (active) { setList(data); setMsg({ type: "", text: "" }); }
      } catch (err) {
        if (active) {
          setList([]);
          setMsg({ type: isNotReady(err) ? "warning" : "error", text: isNotReady(err) ? "The Holiday API is not available on the backend yet." : err.message });
        }
      }
      if (active) setLoading(false);
    });
    return () => { active = false; };
  }, [year]);

  const byDate = useMemo(() => Object.fromEntries(list.map((h) => [h.date, h])), [list]);
  const inMonth = list.filter((h) => Number(h.date.slice(5, 7)) === month + 1);

  const lead = new Date(year, month, 1).getDay();
  const days = new Date(year, month + 1, 0).getDate();
  const cells = [...Array.from({ length: lead }, () => null), ...Array.from({ length: days }, (_, i) => `${year}-${pad(month + 1)}-${pad(i + 1)}`)];

  const move = (n) => {
    const d = new Date(year, month + n, 1);
    setYear(d.getFullYear());
    setMonth(d.getMonth());
  };

  return (
    <MainLayout>
      <div className="mb-6">
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">Holiday Calendar</h1>
        <p className="mt-3 text-sm text-slate-400">Company holidays for the year.</p>
      </div>

      {msg.text && <div className="mb-4"><Alert type={msg.type} message={msg.text} /></div>}

      <div className="grid gap-6 lg:grid-cols-3">
        <div className="rounded-2xl border border-white/10 bg-white/5 p-4 sm:p-5 lg:col-span-2">
          <div className="mb-4 flex items-center justify-between">
            <button onClick={() => move(-1)} className="rounded-full p-2 text-slate-300 hover:bg-white/10" aria-label="Previous month"><ChevronLeft size={18} /></button>
            <h2 className="font-semibold text-slate-100">{MONTHS[month]} {year}{loading && <span className="ml-2 text-xs font-normal text-slate-500">loading...</span>}</h2>
            <button onClick={() => move(1)} className="rounded-full p-2 text-slate-300 hover:bg-white/10" aria-label="Next month"><ChevronRight size={18} /></button>
          </div>
          <div className="grid grid-cols-7 gap-1.5 text-center text-[11px] text-slate-500 sm:gap-2">{WEEK.map((d) => <div key={d}>{d}</div>)}</div>
          <div className="mt-1.5 grid grid-cols-7 gap-1.5 sm:gap-2">
            {cells.map((iso, i) => iso === null ? <div key={`b${i}`} /> : (
              <div
                key={iso}
                title={byDate[iso]?.name}
                className={`flex aspect-square items-center justify-center rounded-lg border text-xs sm:text-sm ${
                  byDate[iso] ? "border-purple-500/40 bg-purple-500/25 font-semibold text-purple-200" : "border-white/10 bg-slate-800/30 text-slate-300"
                }`}
              >
                {Number(iso.slice(8))}
              </div>
            ))}
          </div>
        </div>

        <div className="rounded-2xl border border-white/10 bg-white/5 p-5">
          <h2 className="mb-3 font-semibold text-slate-100">Holidays in {MONTHS[month]}</h2>
          {inMonth.length === 0 ? (
            <p className="text-sm text-slate-400">No holidays this month.</p>
          ) : (
            <ul className="space-y-2 text-sm">
              {inMonth.map((h) => (
                <li key={h.id} className="rounded-lg bg-slate-900/40 px-3 py-2">
                  <p className="font-medium text-slate-100">{h.name}</p>
                  <p className="text-xs text-slate-400">{new Date(`${h.date}T00:00:00`).toLocaleDateString("en-IN", { weekday: "long", day: "2-digit", month: "short" })}{h.type && ` · ${h.type}`}</p>
                </li>
              ))}
            </ul>
          )}
          <p className="mt-4 text-xs text-slate-500">{list.length} holidays in {year}</p>
        </div>
      </div>
    </MainLayout>
  );
}
