"use client";

// T-44  Holiday calendar. GET /api/v1/holidays?year=YYYY. HR Admin / Super Admin can also add and delete holidays.
import { useEffect, useMemo, useState } from "react";
import { ChevronLeft, ChevronRight, Plus, Trash2 } from "lucide-react";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import { getHolidays, createHoliday, deleteHoliday, isNotReady } from "@/services/essService";
import { useSession } from "@/services/features/utils/useSession";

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
  const { role } = useSession();
  const canEdit = ["HR_ADMIN", "SUPER_ADMIN"].includes(role);
  const [reloadKey, setReloadKey] = useState(0); // change it to load the list again
  const [form, setForm] = useState({ date: "", name: "", occasion: "" });
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState("");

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
  }, [year, reloadKey]);

  const handleAdd = async (e) => {
    e.preventDefault();
    setFormError("");
    if (!form.date) return setFormError("Please choose the date.");
    if (!form.name.trim()) return setFormError("Please enter the holiday name.");
    setSaving(true);
    try {
      await createHoliday(form);
      const added = new Date(`${form.date}T00:00:00`);
      setYear(added.getFullYear());
      setMonth(added.getMonth());
      setForm({ date: "", name: "", occasion: "" });
      setMsg({ type: "success", text: "Holiday added." });
      setReloadKey((k) => k + 1);
    } catch (err) {
      setFormError(err.message || "Could not add the holiday.");
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async (h) => {
    if (!window.confirm(`Delete "${h.name}"?`)) return;
    try {
      await deleteHoliday(h.id);
      setMsg({ type: "success", text: "Holiday deleted." });
      setReloadKey((k) => k + 1);
    } catch (err) {
      setMsg({ type: "error", text: err.message || "Could not delete the holiday." });
    }
  };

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
                <li key={h.id} className="relative rounded-lg bg-slate-900/40 px-3 py-2">
                  {canEdit && (
                    <button
                      type="button"
                      onClick={() => handleDelete(h)}
                      aria-label={`Delete ${h.name}`}
                      className="absolute right-2 top-2 rounded-full p-1.5 text-slate-500 transition hover:bg-red-500/15 hover:text-red-400"
                    >
                      <Trash2 size={14} />
                    </button>
                  )}
                  <p className="font-medium text-slate-100">{h.name}</p>
                  <p className="text-xs text-slate-400">{new Date(`${h.date}T00:00:00`).toLocaleDateString("en-IN", { weekday: "long", day: "2-digit", month: "short" })}{h.type && ` · ${h.type}`}</p>
                </li>
              ))}
            </ul>
          )}
          <p className="mt-4 text-xs text-slate-500">{list.length} holidays in {year}</p>

          {canEdit && (
            <form onSubmit={handleAdd} className="mt-5 space-y-3 border-t border-white/10 pt-4">
              <h3 className="text-sm font-semibold text-slate-100">Add a holiday</h3>
              <div>
                <label htmlFor="hol-date" className="mb-1 block text-xs text-slate-400">Date</label>
                <input id="hol-date" type="date" value={form.date} onChange={(e) => setForm({ ...form, date: e.target.value })}
                  className="w-full rounded-xl border border-white/10 bg-slate-900/60 px-3 py-2 text-sm text-slate-100 outline-none focus:border-sky-500" />
              </div>
              <div>
                <label htmlFor="hol-name" className="mb-1 block text-xs text-slate-400">Name</label>
                <input id="hol-name" type="text" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="Christmas"
                  className="w-full rounded-xl border border-white/10 bg-slate-900/60 px-3 py-2 text-sm text-slate-100 outline-none placeholder:text-slate-500 focus:border-sky-500" />
              </div>
              <div>
                <label htmlFor="hol-occ" className="mb-1 block text-xs text-slate-400">Occasion (optional)</label>
                <input id="hol-occ" type="text" value={form.occasion} onChange={(e) => setForm({ ...form, occasion: e.target.value })} placeholder="National holiday"
                  className="w-full rounded-xl border border-white/10 bg-slate-900/60 px-3 py-2 text-sm text-slate-100 outline-none placeholder:text-slate-500 focus:border-sky-500" />
              </div>
              {formError && <p className="text-xs text-red-400" role="alert">{formError}</p>}
              <button type="submit" disabled={saving}
                className="flex w-full items-center justify-center gap-2 rounded-full bg-sky-500 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-sky-400 disabled:opacity-50">
                <Plus size={16} />
                {saving ? "Saving..." : "Add holiday"}
              </button>
            </form>
          )}
        </div>
      </div>
    </MainLayout>
  );
}
