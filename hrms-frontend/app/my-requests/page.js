"use client";

// T-04: Overtime request + Missed Punch regularization (employee self-service)
import { useState } from "react";
import MainLayout from "../components/MainLayout";
import { useSession } from "../../services/features/utils/useSession";
import { useToast } from "../components/features/ToastProvider";
import { requestOvertime, requestMissedPunch } from "../../services/features/attendanceExtrasService";

const field = "mt-1 w-full rounded-lg border border-white/15 bg-slate-950 px-3 py-2 text-sm text-slate-100";
const todayStr = () => new Date().toLocaleDateString("en-CA");

function OvertimeForm({ employeeId, toast }) {
  const [v, setV] = useState({ date: todayStr(), hours: "", reason: "" });
  const [busy, setBusy] = useState(false);
  const submit = async (e) => {
    e.preventDefault();
    if (v.date < todayStr()) return toast.error("Overtime cannot be requested for a past date.");
    setBusy(true);
    try {
      await requestOvertime({ employeeId: Number(employeeId), date: v.date, hours: Number(v.hours), reason: v.reason.trim() });
      toast.success("Overtime request sent."); setV({ date: todayStr(), hours: "", reason: "" });
    } catch (err) { toast.error(err.message || "Could not send the request."); } finally { setBusy(false); }
  };
  return (
    <form onSubmit={submit} className="space-y-3 rounded-2xl border border-white/10 bg-white/5 p-5">
      <h2 className="text-lg font-semibold text-slate-100">Overtime request</h2>
      <label className="block text-sm text-slate-300">Date
        <input type="date" required min={todayStr()} value={v.date} onChange={(e) => setV({ ...v, date: e.target.value })} className={field} /></label>
      <label className="block text-sm text-slate-300">Hours
        <input type="number" required min="0.5" max="12" step="0.5" value={v.hours} onChange={(e) => setV({ ...v, hours: e.target.value })} className={field} /></label>
      <label className="block text-sm text-slate-300">Reason
        <textarea required rows={3} value={v.reason} onChange={(e) => setV({ ...v, reason: e.target.value })} className={field} /></label>
      <button disabled={busy} className="rounded-lg bg-sky-500 px-5 py-2 font-semibold text-white disabled:opacity-50">{busy ? "Sending..." : "Request overtime"}</button>
    </form>
  );
}

function MissedPunchForm({ employeeId, toast }) {
  const [v, setV] = useState({ date: "", type: "CHECK_IN", time: "", reason: "" });
  const [proof, setProof] = useState(null);
  const [busy, setBusy] = useState(false);
  const submit = async (e) => {
    e.preventDefault();
    if (!v.reason.trim()) return toast.error("A reason is required.");
    if (!proof) return toast.error("Please upload proof (photo or PDF).");
    if (proof.size > 5 * 1024 * 1024) return toast.error("Proof must be under 5 MB.");
    setBusy(true);
    try {
      await requestMissedPunch({ employeeId, date: v.date, type: v.type, time: v.time, reason: v.reason.trim(), proof });
      toast.success("Missed punch request sent."); setV({ date: "", type: "CHECK_IN", time: "", reason: "" }); setProof(null);
    } catch (err) { toast.error(err.message || "Could not send the request."); } finally { setBusy(false); }
  };
  return (
    <form onSubmit={submit} className="space-y-3 rounded-2xl border border-white/10 bg-white/5 p-5">
      <h2 className="text-lg font-semibold text-slate-100">Missed punch</h2>
      <label className="block text-sm text-slate-300">Date missed
        <input type="date" required max={todayStr()} value={v.date} onChange={(e) => setV({ ...v, date: e.target.value })} className={field} /></label>
      <label className="block text-sm text-slate-300">Which punch
        <select value={v.type} onChange={(e) => setV({ ...v, type: e.target.value })} className={field}>
          <option value="CHECK_IN">Check-in</option><option value="CHECK_OUT">Check-out</option></select></label>
      <label className="block text-sm text-slate-300">Correct time
        <input type="time" required value={v.time} onChange={(e) => setV({ ...v, time: e.target.value })} className={field} /></label>
      <label className="block text-sm text-slate-300">Reason (required)
        <textarea required rows={3} value={v.reason} onChange={(e) => setV({ ...v, reason: e.target.value })} className={field} /></label>
      <label className="block text-sm text-slate-300">Proof (required)
        <input type="file" required accept="image/*,application/pdf" onChange={(e) => setProof(e.target.files?.[0] || null)} className={field} /></label>
      <button disabled={busy} className="rounded-lg bg-sky-500 px-5 py-2 font-semibold text-white disabled:opacity-50">{busy ? "Sending..." : "Submit"}</button>
    </form>
  );
}

export default function MyRequestsPage() {
  const { employeeId } = useSession();
  const toast = useToast();
  return (
    <MainLayout>
      <div className="mx-auto max-w-5xl space-y-5">
        <h1 className="text-2xl font-bold text-slate-100">Overtime & Missed Punch</h1>
        <div className="grid gap-5 md:grid-cols-2">
          <OvertimeForm employeeId={employeeId} toast={toast} />
          <MissedPunchForm employeeId={employeeId} toast={toast} />
        </div>
      </div>
    </MainLayout>
  );
}
