"use client";

// S-5.1  Unified approval dashboard: Leaves, Expenses, Asset handovers in one page.
//  - tick rows -> "Approve Selected": rows leave the list at once (optimistic UI)
//  - if the backend refuses one, that row comes back with the backend's message
import { useCallback, useEffect, useState } from "react";
import MainLayout from "../../components/MainLayout";
import Alert from "../../components/common/Alert";
import { request } from "@/services/api";
import { ENDPOINTS } from "@/services/endpoints";
import { toList, getPendingExpenses, approveExpense, getPendingHandovers, approveHandover } from "@/services/workflowService";
import { useSession } from "@/services/features/utils/useSession";

const ROLES = ["MANAGER", "HR_ADMIN", "FINANCE_ADMIN", "SUPER_ADMIN"];

const TABS = {
  leaves: {
    label: "Leaves",
    load: async () => toList(await request(ENDPOINTS.leavePendingApprovals)),
    approve: (id) => request(ENDPOINTS.leaveApprove(id), { method: "POST", body: JSON.stringify({ comment: "" }) }),
    title: (r) => r.leaveType || r.leaveTypeName || "Leave",
    detail: (r) => `${r.startDate || ""} to ${r.endDate || ""}`,
  },
  expenses: {
    label: "Expenses",
    load: getPendingExpenses,
    approve: (id) => approveExpense(id, "Approved"),
    title: (r) => r.title || r.category || "Expense",
    detail: (r) => `${r.currency || "INR"} ${Number(r.amount || 0).toLocaleString("en-IN")} on ${r.claimDate || "-"}`,
  },
  assets: {
    label: "Asset handovers",
    load: getPendingHandovers,
    approve: (id) => approveHandover(id, "Approved"),
    title: (r) => `${r.assetName || "Asset"} (${r.assetTag || r.serialNumber || "-"})`,
    detail: (r) => `${r.category || ""} - condition: ${r.conditionStatus || "-"}`,
  },
};

export default function ApprovalsPage() {
  const { role, ready } = useSession();
  const [tab, setTab] = useState("leaves");
  const [rows, setRows] = useState([]);
  const [picked, setPicked] = useState([]);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const cfg = TABS[tab];

  const load = useCallback(async () => {
    try {
      setRows(await TABS[tab].load());
      setError("");
    } catch (e) {
      setRows([]);
      setError(e.message);
    }
  }, [tab]);

  useEffect(() => {
    queueMicrotask(() => {
      setPicked([]);
      load();
    });
  }, [load]);

  const approveSelected = async () => {
    const chosen = rows.filter((r) => picked.includes(r.id));
    const before = rows;
    setRows((list) => list.filter((r) => !picked.includes(r.id))); // instant
    setPicked([]);
    setBusy(true);
    setError("");
    setNotice("");
    const failed = [];
    for (const r of chosen) {
      try {
        await cfg.approve(r.id);
      } catch (e) {
        failed.push({ r, message: e.message });
      }
    }
    if (failed.length) {
      // put the refused rows back
      const back = new Set(failed.map((f) => f.r.id));
      setRows(before.filter((r) => back.has(r.id) || !chosen.some((c) => c.id === r.id)));
      setError(`${failed.length} could not be approved: ${failed[0].message}`);
    }
    if (chosen.length - failed.length > 0) setNotice(`${chosen.length - failed.length} approved.`);
    setBusy(false);
  };

  if (ready && !ROLES.includes(role)) {
    return (
      <MainLayout>
        <Alert type="warning" message="Only managers and admins can approve requests." />
      </MainLayout>
    );
  }

  const allTicked = rows.length > 0 && picked.length === rows.length;

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">Approvals</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">Leaves, expense claims and asset handovers waiting for you.</p>

      <div className="mb-4 flex flex-wrap gap-2" role="tablist">
        {Object.entries(TABS).map(([key, t]) => (
          <button
            key={key}
            type="button"
            role="tab"
            aria-selected={tab === key}
            onClick={() => setTab(key)}
            className={`rounded-full px-5 py-2 text-sm ${tab === key ? "bg-sky-500 text-white" : "bg-white/10 text-slate-300"}`}
          >
            {t.label}
          </button>
        ))}
      </div>

      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}
      {notice && <Alert type="success" message={notice} onClose={() => setNotice("")} className="mb-4" />}

      <div className="mb-3 flex flex-wrap items-center gap-3">
        <label className="flex items-center gap-2 text-sm text-slate-300">
          <input type="checkbox" checked={allTicked} onChange={(e) => setPicked(e.target.checked ? rows.map((r) => r.id) : [])} />
          Select all
        </label>
        <button
          type="button"
          disabled={!picked.length || busy}
          onClick={approveSelected}
          className="rounded-full bg-green-600 px-5 py-2 text-sm font-semibold text-white disabled:opacity-40"
        >
          Approve Selected ({picked.length})
        </button>
        <button type="button" onClick={load} className="rounded-full bg-white/10 px-5 py-2 text-sm text-slate-200">Refresh</button>
      </div>

      <div className="space-y-2">
        {rows.map((r) => (
          <label key={r.id} className="flex cursor-pointer items-center gap-3 rounded-2xl border border-white/10 bg-white/[.03] p-4">
            <input
              type="checkbox"
              checked={picked.includes(r.id)}
              onChange={(e) => setPicked((p) => (e.target.checked ? [...p, r.id] : p.filter((x) => x !== r.id)))}
            />
            <span className="min-w-0 flex-1">
              <span className="block font-medium text-slate-100">{r.employeeName || `Employee #${r.employeeId}`}</span>
              <span className="block text-xs text-slate-400">{cfg.title(r)} - {cfg.detail(r)}</span>
            </span>
            <span className="text-xs text-yellow-300">{r.status || "PENDING"}</span>
          </label>
        ))}
        {rows.length === 0 && <p className="rounded-2xl border border-white/10 p-8 text-center text-sm text-slate-400">Nothing waiting in {cfg.label}.</p>}
      </div>
    </MainLayout>
  );
}
