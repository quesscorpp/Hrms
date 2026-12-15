"use client";

// S-5.2  Offboarding Kanban (HR Admin / Super Admin)
//  - drag a card to another column -> PATCH /offboarding/{id} { status }
//  - the card moves at once; if the backend says no (409 + blockers) it jumps back and shows why
//  - blockers (e.g. "MacBook Pro not returned") show in red on the card
//  - the board reloads every 10 seconds so changes by others show up (real time)
import { useCallback, useEffect, useRef, useState } from "react";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import { OFFBOARDING_LANES, getEmployeeOptions, getOffboarding, moveOffboarding, startOffboarding } from "@/services/workflowService";
import { useSession } from "@/services/features/utils/useSession";

const ROLES = ["HR_ADMIN", "SUPER_ADMIN"];

export default function OffboardingPage() {
  const { role, ready } = useSession();
  const [cards, setCards] = useState([]);
  const [error, setError] = useState("");
  const [overLane, setOverLane] = useState("");
  const dragging = useRef(false);
  // "Start offboarding" form (HR picks an employee and the dates)
  const [formOpen, setFormOpen] = useState(false);
  const [employees, setEmployees] = useState([]);
  const [form, setForm] = useState({ employeeId: "", resignationDate: "", lastWorkingDay: "", reason: "" });
  const [saving, setSaving] = useState(false);
  const [notice, setNotice] = useState("");

  const openForm = async () => {
    setFormOpen(true);
    setError("");
    if (employees.length === 0) {
      try {
        setEmployees(await getEmployeeOptions());
      } catch (e) {
        setError(e.message);
      }
    }
  };

  const submitForm = async (e) => {
    e.preventDefault();
    setError("");
    if (!form.employeeId || !form.resignationDate || !form.lastWorkingDay) return setError("Choose the employee and both dates.");
    if (form.lastWorkingDay < form.resignationDate) return setError("Last working day cannot be before the resignation date.");
    setSaving(true);
    try {
      await startOffboarding({
        employeeId: Number(form.employeeId),
        resignationDate: form.resignationDate,
        lastWorkingDay: form.lastWorkingDay,
        reason: form.reason.trim() || "Resignation",
      });
      setNotice("Offboarding started. The card is in HR clearance.");
      setForm({ employeeId: "", resignationDate: "", lastWorkingDay: "", reason: "" });
      setFormOpen(false);
      await load();
    } catch (err) {
      setError(err.message); // e.g. 409 "An active offboarding workflow already exists"
    } finally {
      setSaving(false);
    }
  };

  const load = useCallback(async () => {
    if (dragging.current) return; // do not reload while a card is being dragged
    try {
      setCards(await getOffboarding());
    } catch (e) {
      setError(e.message);
    }
  }, []);

  useEffect(() => {
    queueMicrotask(load);
    const timer = setInterval(load, 10000);
    return () => clearInterval(timer);
  }, [load]);

  const move = async (id, status) => {
    const card = cards.find((c) => c.id === id);
    if (!card || card.status === status) return;
    const before = cards;
    setCards((list) => list.map((c) => (c.id === id ? { ...c, status } : c))); // instant
    setError("");
    try {
      await moveOffboarding(id, status);
      await load();
    } catch (e) {
      setCards(before); // roll back
      setError(e.message);
    }
  };

  if (ready && !ROLES.includes(role)) {
    return (
      <MainLayout>
        <Alert type="warning" message="Only HR Admin and Super Admin can open the offboarding tracker." />
      </MainLayout>
    );
  }

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">Offboarding tracker</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">
        Drag a card to the next clearance step. A card cannot be completed while blockers remain.
      </p>
      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}
      {notice && <Alert type="success" message={notice} onClose={() => setNotice("")} className="mb-4" />}

      <div className="mb-4">
        {!formOpen ? (
          <button type="button" onClick={openForm} className="rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white">
            Start offboarding
          </button>
        ) : (
          <form onSubmit={submitForm} aria-label="Start offboarding" className="grid gap-3 rounded-2xl border border-white/10 bg-white/[.03] p-4 md:grid-cols-4">
            <div className="md:col-span-2">
              <label htmlFor="ob-emp" className="mb-1 block text-xs font-medium text-slate-300">Employee</label>
              <select id="ob-emp" value={form.employeeId} onChange={(e) => setForm({ ...form, employeeId: e.target.value })} className="w-full rounded-lg border border-white/10 bg-slate-950 px-3 py-2 text-sm text-slate-100" required>
                <option value="">Select employee</option>
                {employees.map((emp) => (
                  <option key={emp.id} value={emp.id}>
                    {[emp.firstName, emp.lastName].filter(Boolean).join(" ") || emp.name || emp.email || `Employee #${emp.id}`} (#{emp.id})
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label htmlFor="ob-res" className="mb-1 block text-xs font-medium text-slate-300">Resignation date</label>
              <input id="ob-res" type="date" value={form.resignationDate} onChange={(e) => setForm({ ...form, resignationDate: e.target.value })} className="w-full rounded-lg border border-white/10 bg-slate-950 px-3 py-2 text-sm text-slate-100" required />
            </div>
            <div>
              <label htmlFor="ob-last" className="mb-1 block text-xs font-medium text-slate-300">Last working day</label>
              <input id="ob-last" type="date" value={form.lastWorkingDay} min={form.resignationDate || undefined} onChange={(e) => setForm({ ...form, lastWorkingDay: e.target.value })} className="w-full rounded-lg border border-white/10 bg-slate-950 px-3 py-2 text-sm text-slate-100" required />
            </div>
            <div className="md:col-span-3">
              <label htmlFor="ob-reason" className="mb-1 block text-xs font-medium text-slate-300">Reason</label>
              <input id="ob-reason" type="text" value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} placeholder="Resignation" className="w-full rounded-lg border border-white/10 bg-slate-950 px-3 py-2 text-sm text-slate-100" />
            </div>
            <div className="flex items-end gap-2">
              <button type="submit" disabled={saving} className="rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white disabled:opacity-50">{saving ? "Starting..." : "Start"}</button>
              <button type="button" onClick={() => setFormOpen(false)} className="rounded-full bg-white/10 px-4 py-2 text-sm text-slate-200">Cancel</button>
            </div>
          </form>
        )}
      </div>

      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
        {OFFBOARDING_LANES.map((lane) => {
          const list = cards.filter((c) => c.status === lane.key);
          return (
            <section
              key={lane.key}
              aria-label={lane.label}
              onDragOver={(e) => {
                e.preventDefault();
                setOverLane(lane.key);
              }}
              onDragLeave={() => setOverLane("")}
              onDrop={(e) => {
                e.preventDefault();
                setOverLane("");
                dragging.current = false;
                move(Number(e.dataTransfer.getData("text/plain")), lane.key);
              }}
              className={`min-h-64 rounded-2xl border p-3 ${
                overLane === lane.key ? "border-sky-400 bg-sky-500/10" : "border-white/10 bg-white/[.03]"
              }`}
            >
              <h2 className="mb-3 text-sm font-semibold text-slate-200">
                {lane.label} <span className="text-xs text-slate-500">({list.length})</span>
              </h2>
              <div className="space-y-3">
                {list.map((c) => (
                  <article
                    key={c.id}
                    draggable
                    onDragStart={(e) => {
                      dragging.current = true;
                      e.dataTransfer.setData("text/plain", String(c.id));
                    }}
                    onDragEnd={() => {
                      dragging.current = false;
                    }}
                    className="cursor-grab rounded-xl border border-white/10 bg-slate-900 p-3"
                  >
                    <p className="font-medium text-slate-100">{c.employeeName || `Employee #${c.employeeId}`}</p>
                    <p className="mt-1 text-xs text-slate-400">Last day: {c.exitDate || "-"}</p>
                    {(c.blockers || []).map((b, i) => (
                      <p key={i} className="mt-2 rounded-lg bg-red-500/10 px-2 py-1 text-xs text-red-300">
                        Blocker: {typeof b === "string" ? b : b.description || b.message}
                      </p>
                    ))}
                    {/* keyboard / phone users cannot drag, so they get a menu too */}
                    <select
                      aria-label={`Move ${c.employeeName || c.id} to`}
                      value={c.status}
                      onChange={(e) => move(c.id, e.target.value)}
                      className="mt-3 w-full rounded-lg border border-white/10 bg-slate-950 px-2 py-1.5 text-xs text-slate-200"
                    >
                      {OFFBOARDING_LANES.map((l) => (
                        <option key={l.key} value={l.key}>{l.label}</option>
                      ))}
                    </select>
                  </article>
                ))}
                {list.length === 0 && <p className="py-6 text-center text-xs text-slate-500">Nothing here</p>}
              </div>
            </section>
          );
        })}
      </div>
    </MainLayout>
  );
}
