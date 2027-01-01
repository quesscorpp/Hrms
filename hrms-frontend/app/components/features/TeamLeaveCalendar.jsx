"use client";

// T-5.3  Team calendar (Manager ESS): month view of approved leaves + holidays, colour-coded PER EMPLOYEE.
// Built for 50+ people without lag:
//  - leaves are fetched ONCE and filtered per month in memory (no request when you change month)
//  - one pass builds the day map; each day cell is React.memo, so hovering never re-renders the grid
//  - ONE shared tooltip (not one per cell); at most 3 chips per day + "+N more"
// Hover (or keyboard focus) on a chip shows the employee name and leave type.
import { memo, useCallback, useEffect, useMemo, useRef, useState } from "react";
import Alert from "./Alert.jsx";
import TeamCalendarFilters, { NO_FILTERS, hasFilters } from "./TeamCalendarFilters.jsx";
import { CalendarSkeleton } from "../Skeleton.js";
import { getTeamLeaves } from "../../../services/features/teamCalendarService.js";
import { getHolidays } from "../../../services/essService.js";
import { MONTH_NAMES, WEEKDAYS, buildMonthGrid, toISO } from "../../../services/features/utils/calendarHelpers.js";
import { buildLeaveMonth, holidaysByDay } from "../../../services/features/utils/leaveCalendarHelpers.js";
import { callApi } from "../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../services/features/utils/getErrorMessage.js";

const MAX_CHIPS = 3;

const Day = memo(function Day({ cell, entries, holiday, isToday, selected, dim, onSelect }) {
  const shown = entries.slice(0, MAX_CHIPS);
  const more = entries.length - shown.length;
  const weekend = cell.weekday === 0 || cell.weekday === 6;
  return (
    <div className={`flex h-20 min-w-0 flex-col rounded-lg border p-1 text-left sm:h-28 sm:p-1.5 ${holiday ? "border-amber-500/40 bg-amber-500/10" : weekend ? "border-white/5 bg-white/[.02]" : "border-white/10 bg-[#111833]"} ${isToday ? "ring-2 ring-sky-500" : ""} ${selected ? "outline outline-2 outline-white/60" : ""}`}>
      <button type="button" onClick={() => onSelect(cell.day)} aria-label={`${cell.key}${holiday ? `, holiday ${holiday.name}` : ""}, ${entries.length} on leave`}
        className="flex w-full items-center justify-between text-xs font-semibold text-slate-200">
        <span>{cell.day}</span>
        {entries.length > 0 && <span className="rounded-full bg-white/10 px-1.5 text-[10px] text-slate-300 sm:hidden">{entries.length}</span>}
      </button>
      {holiday && <p className="mt-0.5 truncate text-[10px] font-medium text-amber-300 sm:text-[11px]" data-tip={`Holiday: ${holiday.name}`} tabIndex={0}>{holiday.name}</p>}
      {/* phones: coloured dots; tablets+: initials chips */}
      <div className="mt-auto flex flex-wrap gap-0.5 sm:hidden" aria-hidden="true">
        {shown.map((e, i) => <span key={i} className="h-2 w-2 rounded-full" style={{ background: e.color, opacity: dim && dim !== e.id ? 0.25 : 1 }} />)}
      </div>
      <ul className="mt-auto hidden space-y-0.5 sm:block">
        {shown.map((e, i) => (
          <li key={i}>
            <span tabIndex={0} data-tip={`${e.name} — ${e.type}`} data-sub={e.start === e.end ? e.start : `${e.start} to ${e.end}`}
              className="block truncate rounded px-1 text-[11px] font-medium leading-4 text-white"
              style={{ background: e.color, opacity: dim && dim !== e.id ? 0.25 : 1 }}>
              {e.name.split(" ")[0]}
            </span>
          </li>
        ))}
        {more > 0 && <li><button type="button" onClick={() => onSelect(cell.day)} className="text-[11px] text-sky-300">+{more} more</button></li>}
      </ul>
    </div>
  );
});

export default function TeamLeaveCalendar() {
  const now = new Date();
  const [year, setYear] = useState(now.getFullYear());
  const [month, setMonth] = useState(now.getMonth());
  const [leaves, setLeaves] = useState(null);
  const [holidays, setHolidays] = useState({}); // year -> list
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [selected, setSelected] = useState(null);
  const [focusId, setFocusId] = useState(""); // highlight one employee
  const [filters, setFilters] = useState(NO_FILTERS); // HRMS-35: department / team / project
  const [tip, setTip] = useState(null); // { text, sub, x, y }
  const box = useRef(null);

  const loadLeaves = useCallback(async () => {
    setLoading(true);
    setError("");
    const r = await callApi(() => getTeamLeaves(filters));
    if (r.ok) setLeaves(Array.isArray(r.data) ? r.data : r.data?.content ?? []);
    else {
      setLeaves([]);
      setError(r.status === 401 || r.status === 403 ? "Access denied. Only managers and HR can view the team calendar." : getErrorMessage(r));
    }
    setLoading(false);
  }, [filters]);

  useEffect(() => { queueMicrotask(loadLeaves); }, [loadLeaves]);

  // holidays: one request per year, cached
  useEffect(() => {
    if (holidays[year]) return;
    let off = false;
    getHolidays(year).then((l) => !off && setHolidays((h) => ({ ...h, [year]: l }))).catch(() => !off && setHolidays((h) => ({ ...h, [year]: [] })));
    return () => { off = true; };
  }, [year, holidays]);

  const cells = useMemo(() => buildMonthGrid(year, month), [year, month]);
  const { days, people } = useMemo(() => buildLeaveMonth(leaves || [], year, month), [leaves, year, month]);
  const hols = useMemo(() => holidaysByDay(holidays[year], year, month), [holidays, year, month]);
  const todayKey = toISO(now.getFullYear(), now.getMonth(), now.getDate());

  const go = (delta) => {
    const d = new Date(year, month + delta, 1);
    setYear(d.getFullYear());
    setMonth(d.getMonth());
    setSelected(null);
  };
  const onSelect = useCallback((d) => setSelected((s) => (s === d ? null : d)), [setSelected]);

  // shared tooltip via event delegation (mouse hover + keyboard focus)
  const show = (e) => {
    const el = e.target.closest?.("[data-tip]");
    if (!el || !box.current) return setTip(null);
    const r = el.getBoundingClientRect();
    const b = box.current.getBoundingClientRect();
    setTip({ text: el.dataset.tip, sub: el.dataset.sub, x: Math.min(Math.max(r.left - b.left, 0), b.width - 180), y: r.bottom - b.top + 4 });
  };
  const hide = () => setTip(null);

  const sel = selected ? days[selected] || [] : null;
  const monthHolidays = Object.entries(hols).sort((a, b) => a[0] - b[0]);

  return (
    <div className="rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
      <TeamCalendarFilters value={filters} onChange={(next) => { setFilters(next); setSelected(null); setFocusId(""); }} />

      <div className="mb-4 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <h2 className="text-xl font-bold text-slate-100" aria-live="polite">{MONTH_NAMES[month]} {year}</h2>
        <div className="flex gap-2">
          <button type="button" onClick={() => go(-1)} aria-label="Previous month" className="rounded-lg bg-slate-800 px-4 py-2 text-sm font-medium hover:bg-white/10">←</button>
          <button type="button" onClick={() => { setYear(now.getFullYear()); setMonth(now.getMonth()); }} className="rounded-lg bg-sky-500/10 px-4 py-2 text-sm font-medium text-sky-300 hover:bg-sky-500/15">Today</button>
          <button type="button" onClick={() => go(1)} aria-label="Next month" className="rounded-lg bg-slate-800 px-4 py-2 text-sm font-medium hover:bg-white/10">→</button>
          <button type="button" onClick={loadLeaves} className="rounded-lg bg-slate-800 px-4 py-2 text-sm hover:bg-white/10">Refresh</button>
        </div>
      </div>

      <Alert type="error" message={error} />
      {loading && <CalendarSkeleton />}

      {!loading && (
        <div className="grid gap-4 lg:grid-cols-[1fr_220px]">
          <div ref={box} className="relative min-w-0" onMouseOver={show} onMouseOut={hide} onFocus={show} onBlur={hide}>
            <div className="grid grid-cols-7 gap-1 text-center text-xs font-semibold uppercase text-slate-400" aria-hidden="true">
              {WEEKDAYS.map((d) => <div key={d} className="py-1">{d}</div>)}
            </div>
            <div className="grid grid-cols-7 gap-1" role="group" aria-label={`Team leave calendar for ${MONTH_NAMES[month]} ${year}`}>
              {cells.map((cell, i) =>
                cell ? (
                  <Day key={cell.key} cell={cell} entries={days[cell.day] || []} holiday={hols[cell.day]} isToday={cell.key === todayKey}
                    selected={selected === cell.day} dim={focusId} onSelect={onSelect} />
                ) : <div key={`b${i}`} />
              )}
            </div>
            {tip && (
              <div role="tooltip" style={{ left: tip.x, top: tip.y }} className="pointer-events-none absolute z-30 w-44 rounded-lg border border-white/10 bg-[#0f1a2e] p-2 text-xs text-slate-100 shadow-lg">
                <p className="font-semibold">{tip.text}</p>
                {tip.sub && <p className="text-slate-400">{tip.sub}</p>}
              </div>
            )}
            {!error && (leaves || []).length === 0 && <p className="mt-4 text-center text-sm text-slate-400">{hasFilters(filters) ? "No approved leaves match these filters." : "No approved leaves found for your team."}</p>}
          </div>

          <aside aria-label="Team members on leave this month">
            <h3 className="mb-2 text-sm font-semibold text-slate-200">On leave this month ({people.length})</h3>
            <ul className="max-h-72 space-y-1 overflow-y-auto pr-1">
              {people.map((p) => (
                <li key={p.id}>
                  <button type="button" aria-pressed={focusId === p.id} onClick={() => setFocusId(focusId === p.id ? "" : p.id)}
                    className={`flex w-full items-center gap-2 rounded-lg px-2 py-1.5 text-left text-sm ${focusId === p.id ? "bg-white/10" : "hover:bg-white/5"}`}>
                    <span className="h-3 w-3 shrink-0 rounded-full" style={{ background: p.color }} aria-hidden="true" />
                    <span className="min-w-0 flex-1 truncate text-slate-200">{p.name}</span>
                    <span className="text-xs text-slate-400">{p.count}</span>
                  </button>
                </li>
              ))}
              {people.length === 0 && <li className="text-xs text-slate-400">Nobody is on leave.</li>}
            </ul>
            {monthHolidays.length > 0 && (
              <>
                <h3 className="mb-1 mt-4 text-sm font-semibold text-slate-200">Holidays</h3>
                <ul className="space-y-1 text-xs text-amber-300">
                  {monthHolidays.map(([d, h]) => <li key={d}>{d} {MONTH_NAMES[month].slice(0, 3)} · {h.name}</li>)}
                </ul>
              </>
            )}
          </aside>
        </div>
      )}

      {selected && sel && (
        <div className="mt-5 rounded-xl border border-white/10 bg-[#0f1a2e] p-4" role="region" aria-label="Selected day details">
          <p className="font-semibold text-slate-100">{toISO(year, month, selected)}{hols[selected] ? ` · Holiday: ${hols[selected].name}` : ""}</p>
          {sel.length === 0 ? <p className="mt-1 text-sm text-slate-400">Nobody is on leave.</p> : (
            <ul className="mt-2 grid gap-1 sm:grid-cols-2">
              {sel.map((e, i) => (
                <li key={i} className="flex items-center gap-2 text-sm text-slate-200">
                  <span className="h-3 w-3 shrink-0 rounded-full" style={{ background: e.color }} aria-hidden="true" />
                  {e.name} <span className="text-slate-400">· {e.type}</span>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}
