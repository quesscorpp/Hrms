"use client";

// S-04  OT & Missed-punch regularization approvals (Manager / HR Admin / Super Admin)
//  - tick rows -> "Approve Selected" (bulk-action). Rows leave the list at once (optimistic UI);
//    a row the backend refuses (e.g. your own request) comes back with the reason.
//  - Reject opens a box: a comment is MANDATORY (the button stays off until you type one)
//  - HR / Super Admin also get "Awaiting HR": manager-approved regularizations -> "Finalize"
import { useCallback, useEffect, useState } from "react";
import MainLayout from "../../components/MainLayout";
import Alert from "../../components/common/Alert";
import {
  getPendingOvertime, getPendingRegularizations, getRegularizationsByStatus,
  approveOvertime, rejectOvertime, bulkOvertime,
  approveRegularization, rejectRegularization, bulkRegularization, hrRegularize,
} from "@/services/workflowService";
import { useSession } from "@/services/features/utils/useSession";
import { friendlyError } from "@/services/friendlyError";

const ROLES = ["MANAGER", "HR_ADMIN", "SUPER_ADMIN"];

const TABS = {
  overtime: {
    label: "Overtime",
    load: getPendingOvertime,
    approve: approveOvertime,
    reject: rejectOvertime,
    bulk: bulkOvertime,
    detail: (r) => `${r.date || r.otDate || "-"} - ${r.hours ?? r.otHours ?? r.requestedHours ?? "?"} h - ${r.reason || ""}`,
  },
  regularization: {
    label: "Missed punch",
    load: getPendingRegularizations,
    approve: approveRegularization,
    reject: rejectRegularization,
    bulk: bulkRegularization,
    detail: (r) => `${r.date || r.attendanceDate || "-"} - ${r.missedType || ""} ${r.requestedCheckIn || "-"} to ${r.requestedCheckOut || "-"} - ${r.reason || ""}`,
  },
  hr: {
    label: "Awaiting HR",
    hrOnly: true,
    load: () => getRegularizationsByStatus("MANAGER_APPROVED"),
    detail: (r) => `${r.date || r.attendanceDate || "-"} - ${r.missedType || ""} ${r.requestedCheckIn || "-"} to ${r.requestedCheckOut || "-"} - ${r.reason || ""}`,
  },
};

export default function OtRegularizationPage() {
  const { role, ready } = useSession();
  const isHr = ["HR_ADMIN", "SUPER_ADMIN"].includes(role);
  const [tab, setTab] = useState("overtime");
  const [rows, setRows] = useState([]);
  const [picked, setPicked] = useState([]);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [rejecting, setRejecting] = useState(null); // row being rejected
  const [comment, setComment] = useState("");
  const cfg = TABS[tab];

  const load = useCallback(async () => {
    try {
      setRows(await TABS[tab].load());
      setError("");
    } catch (e) {
      setRows([]);
      setError(friendlyError(e, "Overtime and regularization approvals"));
    }
  }, [tab]);

  useEffect(() => {
    queueMicrotask(() => {
      setPicked([]);
      load();
    });
  }, [load]);

  const bulkApprove = async () => {
    const ids = picked;
    const before = rows;
    setRows((list) => list.filter((r) => !ids.includes(r.id))); // instant
    setPicked([]);
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await cfg.bulk(ids, "APPROVE", "");
      setNotice(`${ids.length} approved.`);
    } catch (e) {
      setRows(before); // roll back
      setError(e.message);
    } finally {
      setBusy(false);
      load();
    }
  };

  const approveOne = async (r) => {
    const before = rows;
    setRows((list) => list.filter((x) => x.id !== r.id));
    setError("");
    try {
      await cfg.approve(r.id, "");
      setNotice("Approved.");
    } catch (e) {
      setRows(before);
      setError(e.message);
    }
  };

  const finalize = async (r) => {
    const before = rows;
    setRows((list) => list.filter((x) => x.id !== r.id));
    setError("");
    try {
      await hrRegularize(r.id);
      setNotice("Regularized.");
    } catch (e) {
      setRows(before);
      setError(e.message);
    }
  };

  const confirmReject = async () => {
    if (!comment.trim()) return;
    const r = rejecting;
    const before = rows;
    setRows((list) => list.filter((x) => x.id !== r.id));
    setRejecting(null);
    setError("");
    try {
      await cfg.reject(r.id, comment.trim());
      setNotice("Rejected.");
    } catch (e) {
      setRows(before);
      setError(e.message);
    }
    setComment("");
  };

  if (ready && !ROLES.includes(role)) {
    return (
      <MainLayout>
        <Alert type="warning" message="Only managers and admins can approve overtime and missed punches." />
      </MainLayout>
    );
  }

  const allTicked = rows.length > 0 && picked.length === rows.length;

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">Overtime &amp; missed-punch approvals</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">Approve in bulk, or reject with a comment.</p>

      <div className="mb-4 flex flex-wrap gap-2" role="tablist">
        {Object.entries(TABS).filter(([, t]) => !t.hrOnly || isHr).map(([key, t]) => (
          <button key={key} type="button" role="tab" aria-selected={tab === key} onClick={() => setTab(key)}
            className={`rounded-full px-5 py-2 text-sm ${tab === key ? "bg-sky-500 text-white" : "bg-white/10 text-slate-300"}`}>
            {t.label}
          </button>
        ))}
      </div>

      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}
      {notice && <Alert type="success" message={notice} onClose={() => setNotice("")} className="mb-4" />}

      {tab !== "hr" && (
        <div className="mb-3 flex flex-wrap items-center gap-3">
          <label className="flex items-center gap-2 text-sm text-slate-300">
            <input type="checkbox" checked={allTicked} onChange={(e) => setPicked(e.target.checked ? rows.map((r) => r.id) : [])} />
            Select all
          </label>
          <button type="button" disabled={!picked.length || busy} onClick={bulkApprove}
            className="rounded-full bg-green-600 px-5 py-2 text-sm font-semibold text-white disabled:opacity-40">
            Approve Selected ({picked.length})
          </button>
          <button type="button" onClick={load} className="rounded-full bg-white/10 px-5 py-2 text-sm text-slate-200">Refresh</button>
        </div>
      )}

      <div className="space-y-2">
        {rows.map((r) => (
          <div key={r.id} className="flex flex-wrap items-center gap-3 rounded-2xl border border-white/10 bg-white/[.03] p-4">
            {tab !== "hr" && (
              <input type="checkbox" aria-label={`Select request ${r.id}`} checked={picked.includes(r.id)}
                onChange={(e) => setPicked((p) => (e.target.checked ? [...p, r.id] : p.filter((x) => x !== r.id)))} />
            )}
            <div className="min-w-0 flex-1">
              <p className="font-medium text-slate-100">{r.employeeName || `Employee #${r.employeeId}`}</p>
              <p className="text-xs text-slate-400">{cfg.detail(r)}</p>
            </div>
            <span className="text-xs text-yellow-300">{r.status}</span>
            <div className="flex gap-2 whitespace-nowrap">
              {tab === "hr" ? (
                <button type="button" onClick={() => finalize(r)} className="rounded-full bg-green-600 px-4 py-1.5 text-xs font-semibold text-white">Finalize</button>
              ) : (
                <>
                  <button type="button" onClick={() => approveOne(r)} className="rounded-full bg-green-600 px-4 py-1.5 text-xs font-semibold text-white">Approve</button>
                  <button type="button" onClick={() => { setRejecting(r); setComment(""); }} className="rounded-full bg-red-600 px-4 py-1.5 text-xs font-semibold text-white">Reject</button>
                </>
              )}
            </div>
          </div>
        ))}
        {rows.length === 0 && <p className="rounded-2xl border border-white/10 p-8 text-center text-sm text-slate-400">Nothing waiting in {cfg.label}.</p>}
      </div>

      {rejecting && (
        <div role="dialog" aria-modal="true" aria-label="Reject request" className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" onClick={() => setRejecting(null)}>
          <div onClick={(e) => e.stopPropagation()} className="w-full max-w-md space-y-3 rounded-2xl bg-[#111833] p-5">
            <h2 className="text-base font-semibold text-slate-100">Reject {rejecting.employeeName || `request ${rejecting.id}`}</h2>
            <label className="block text-xs text-slate-400">Comment (required)
              <textarea rows={3} value={comment} onChange={(e) => setComment(e.target.value)} autoFocus
                className="mt-1 block w-full rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm text-slate-100" />
            </label>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setRejecting(null)} className="rounded-full bg-white/10 px-5 py-2 text-sm text-slate-200">Cancel</button>
              <button type="button" disabled={!comment.trim()} onClick={confirmReject} className="rounded-full bg-red-600 px-5 py-2 text-sm font-semibold text-white disabled:opacity-40">Reject</button>
            </div>
          </div>
        </div>
      )}
    </MainLayout>
  );
}
