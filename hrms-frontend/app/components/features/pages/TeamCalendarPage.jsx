"use client";

import { useState } from "react";
import TeamCalendar from "../TeamCalendar.jsx";
import TeamLeaveCalendar from "../TeamLeaveCalendar.jsx";

// T-5.3: "Leaves & holidays" (colour per employee) is the default view; the older attendance view stays available.
export default function TeamCalendarPage() {
  const [view, setView] = useState("leaves");
  const tab = (id, text) => (
    <button type="button" role="tab" aria-selected={view === id} onClick={() => setView(id)}
      className={`rounded-full px-4 py-2 text-sm font-medium ${view === id ? "bg-sky-500 text-white" : "bg-white/5 text-slate-300 hover:bg-white/10"}`}>{text}</button>
  );
  return (
    <div className="mx-auto max-w-6xl">
      <h1 className="text-2xl font-bold text-slate-100">Team Calendar</h1>
      <p className="mb-4 mt-1 text-sm text-slate-400">
        {view === "leaves" ? "Who is on leave and which days are holidays. Each person has their own colour. Hover a name for the leave type." : "See who is present, absent or on leave. Hover over a day for details."}
      </p>
      <div role="tablist" aria-label="Calendar view" className="mb-4 flex gap-2">{tab("leaves", "Leaves & holidays")}{tab("attendance", "Attendance")}</div>
      {view === "leaves" ? <TeamLeaveCalendar /> : <TeamCalendar />}
    </div>
  );
}
