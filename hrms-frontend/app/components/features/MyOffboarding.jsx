"use client";

// T-5.2  Offboarding self-service for a resigning employee.
//  - clearance checklist (Manager / IT / Finance / Assets) with LIVE status: reloaded every 10 s, paused while the tab is hidden
//  - handover notes: ONE submission. After it, the box is strictly read-only (readOnly + no submit button + server 409 is handled too)
import { useCallback, useEffect, useRef, useState } from "react";
import Alert from "./Alert.jsx";
import { ListSkeleton } from "../Skeleton.js";
import useDialogA11y from "../common/useDialogA11y.js";
import { useToast } from "./ToastProvider.jsx";
import { getMyOffboarding, getOffboardingSummary, submitHandoverNotes } from "../../../services/essWorkflowService.js";
import { formatDate } from "../../../services/api.js";

const POLL_MS = 10000;
const MAX_NOTES = 5000;

const isCleared = (s) => String(s || "").toUpperCase() === "CLEARED";

function Step({ title, done, detail, pendingText = "Pending" }) {
  return (
    <li className="flex items-start gap-3 rounded-xl border border-white/10 bg-white/5 p-3">
      <span aria-hidden="true" className={`mt-0.5 flex h-6 w-6 shrink-0 items-center justify-center rounded-full text-xs font-bold ${done ? "bg-green-600 text-white" : "bg-yellow-500/20 text-yellow-300"}`}>{done ? "✓" : "…"}</span>
      <div className="min-w-0 flex-1">
        <p className="text-sm font-medium text-slate-100">{title}</p>
        <p className="text-xs text-slate-400">{detail}</p>
      </div>
      <span className={`shrink-0 rounded-full px-2.5 py-0.5 text-xs font-medium ${done ? "bg-green-500/15 text-green-300" : "bg-yellow-500/15 text-yellow-300"}`}>{done ? "Cleared" : pendingText}</span>
    </li>
  );
}

function ConfirmDialog({ onConfirm, onCancel, busy }) {
  const ref = useDialogA11y(onCancel);
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" onClick={onCancel}>
      <div role="alertdialog" aria-modal="true" aria-labelledby="hn-title" aria-describedby="hn-desc" ref={ref} tabIndex={-1} onClick={(e) => e.stopPropagation()} className="w-full max-w-sm rounded-2xl bg-[#111833] p-5 shadow-xl">
        <h3 id="hn-title" className="font-semibold text-slate-100">Submit handover notes?</h3>
        <p id="hn-desc" className="mt-2 text-sm text-slate-300">Once submitted, the notes become read-only and cannot be edited.</p>
        <div className="mt-4 flex justify-end gap-2">
          <button type="button" onClick={onCancel} className="rounded-full bg-white/10 px-4 py-2 text-sm text-slate-200">Go back</button>
          <button type="button" onClick={onConfirm} disabled={busy} className="rounded-full bg-sky-500 px-4 py-2 text-sm font-semibold text-white disabled:opacity-50">{busy ? "Submitting..." : "Submit"}</button>
        </div>
      </div>
    </div>
  );
}

export default function MyOffboarding({ employeeId }) {
  const [record, setRecord] = useState(null); // offboarding entity
  const [summary, setSummary] = useState(null); // { unreturnedAssetsCount, blockers, handoverReadOnly }
  const [loading, setLoading] = useState(Boolean(employeeId));
  const [error, setError] = useState("");
  const [updated, setUpdated] = useState(null);
  const [draft, setDraft] = useState("");
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const submitting = useRef(false);
  const toast = useToast();

  const load = useCallback(async () => {
    try {
      const rec = await getMyOffboarding(employeeId);
      if (!rec) {
        setRecord(null);
        setSummary(null);
      } else {
        const sum = await getOffboardingSummary(rec.id).catch(() => null);
        setRecord(sum?.offboarding || rec);
        setSummary(sum);
      }
      setUpdated(new Date());
      setError("");
    } catch (e) {
      setError(e.message || "Could not load your offboarding status.");
    }
    setLoading(false);
  }, [employeeId]);

  useEffect(() => {
    if (!employeeId) return;
    queueMicrotask(load);
    const timer = setInterval(() => {
      if (document.visibilityState === "visible" && !submitting.current) load();
    }, POLL_MS);
    const onVisible = () => document.visibilityState === "visible" && load();
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      clearInterval(timer);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [employeeId, load]);

  const submittedAt = record?.handoverSubmittedAt;
  const closed = ["COMPLETED", "CANCELLED"].includes(String(record?.status).toUpperCase());
  const locked = Boolean(submittedAt) || Boolean(summary?.handoverReadOnly) || closed; // strictly read-only
  const notes = locked ? record?.handoverNotes || "" : draft;

  const doSubmit = async () => {
    if (locked || submitting.current || !draft.trim()) return; // never send twice
    submitting.current = true;
    setBusy(true);
    try {
      const saved = await submitHandoverNotes(record.id, draft.trim());
      setRecord((r) => ({ ...r, ...saved }));
      setSummary((s) => ({ ...(s || {}), handoverReadOnly: true }));
      toast.success("Handover notes submitted");
    } catch (e) {
      setError(e.message || "Could not submit the notes.");
      if (/already been submitted|read-only/i.test(e.message || "")) await load(); // somebody/another tab already locked it
    }
    submitting.current = false;
    setBusy(false);
    setConfirm(false);
  };

  if (!employeeId) {
    return <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-6 text-center text-sm text-slate-400">Your login is not linked to an employee record.</p>;
  }
  if (loading) return <ListSkeleton rows={4} label="Loading offboarding status" />;

  if (!record) {
    return (
      <div>
        <Alert type="error" message={error} />
        <div className="rounded-xl border border-white/10 px-4 py-12 text-center">
          <p className="font-semibold text-slate-300">No offboarding in progress</p>
          <p className="text-sm text-slate-400">If you have resigned, HR starts the exit process and your checklist will appear here.</p>
        </div>
      </div>
    );
  }

  const unreturned = Number(summary?.unreturnedAssetsCount ?? 0);
  const assetBlockers = (summary?.blockers || []).filter((b) => /not returned/i.test(b));
  const who = (by, at) => (at ? `Cleared by ${by || "admin"} on ${formatDate(at)}` : "Waiting for clearance");

  return (
    <div className="space-y-8">
      <Alert type="error" message={error} onClose={() => setError("")} />

      <dl className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        {[["Resignation date", formatDate(record.resignationDate)], ["Last working day", formatDate(record.lastWorkingDay)], ["Status", String(record.status || "").replace(/_/g, " ")], ["F&F settlement", record.fnfSettled ? "Settled" : "Not yet"]].map(([k, v]) => (
          <div key={k} className="rounded-xl border border-white/10 bg-white/5 p-3">
            <dt className="text-xs text-slate-400">{k}</dt>
            <dd className="text-sm font-semibold text-slate-100">{v || "—"}</dd>
          </div>
        ))}
      </dl>

      <section aria-labelledby="clearance-title">
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h2 id="clearance-title" className="text-lg font-semibold text-slate-100">Clearance checklist</h2>
          <p className="text-xs text-slate-400" aria-live="polite">Live{updated ? `, updated ${updated.toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit", second: "2-digit" })}` : ""}</p>
        </div>
        <ul className="space-y-2">
          <Step title="Manager clearance" done={isCleared(record.managerClearanceStatus)} detail={who(record.managerClearedBy, record.managerClearedAt)} />
          <Step title="IT clearance" done={isCleared(record.itClearanceStatus)} detail={who(record.itClearedBy, record.itClearedAt)} />
          <Step title="Finance clearance" done={isCleared(record.financeClearanceStatus)} detail={who(record.financeClearedBy, record.financeClearedAt)} />
          <Step title="Return of company assets" done={unreturned === 0 && assetBlockers.length === 0}
            detail={unreturned === 0 && assetBlockers.length === 0 ? "All assets returned" : assetBlockers.join("; ") || `${unreturned} asset(s) still with you`} pendingText="Not returned" />
        </ul>
      </section>

      <section aria-labelledby="handover-title">
        <h2 id="handover-title" className="mb-1 text-lg font-semibold text-slate-100">Handover notes</h2>
        <p className="mb-3 text-sm text-slate-400">Describe pending work, system access owners, files and contacts for your successor. You can submit only once.</p>
        <form onSubmit={(e) => { e.preventDefault(); if (!locked && draft.trim()) setConfirm(true); }}>
          <label htmlFor="handover-notes" className="sr-only">Handover notes</label>
          <textarea
            id="handover-notes"
            rows={8}
            maxLength={MAX_NOTES}
            value={notes}
            readOnly={locked}
            aria-readonly={locked}
            onChange={(e) => !locked && setDraft(e.target.value)}
            placeholder={locked ? "" : "Write your handover notes here..."}
            className={`w-full rounded-xl border px-3 py-2 text-sm text-slate-100 outline-none ${locked ? "cursor-not-allowed border-white/10 bg-white/5 opacity-90" : "border-white/15 bg-transparent focus:ring-2 focus:ring-sky-500"}`}
          />
          <div className="mt-2 flex flex-wrap items-center justify-between gap-3">
            {locked ? (
              <p className="text-sm text-green-300" role="status">🔒 {submittedAt ? `Submitted on ${formatDate(submittedAt)}.` : "Locked."} These notes are now read-only.</p>
            ) : (
              <>
                <p className="text-xs text-slate-400">{draft.length}/{MAX_NOTES}</p>
                <button type="submit" disabled={!draft.trim() || busy} className="w-full rounded-full bg-sky-500 px-6 py-2.5 text-sm font-semibold text-white disabled:opacity-50 sm:w-auto">Submit handover notes</button>
              </>
            )}
          </div>
        </form>
      </section>

      {confirm && <ConfirmDialog busy={busy} onConfirm={doSubmit} onCancel={() => setConfirm(false)} />}
    </div>
  );
}
