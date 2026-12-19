"use client";

// S-06  Assets (HR Admin / Super Admin): list, add, assign to an employee, mark returned.
import { useCallback, useEffect, useState } from "react";
import { Plus, UserPlus, Undo2 } from "lucide-react";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import StatusBadge from "../components/common/StatusBadge";
import { getAssets, createAsset, assignAsset, returnAsset, toList } from "@/services/workflowService";
import { request } from "@/services/api";
import { ENDPOINTS } from "@/services/endpoints";
import { useSession } from "@/services/features/utils/useSession";

const ROLES = ["HR_ADMIN", "SUPER_ADMIN"];
const CONDITIONS = ["GOOD", "FAIR", "DAMAGED"];
const input = "w-full rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm text-slate-100";

export default function AssetsPage() {
  const { role, ready } = useSession();
  const [assets, setAssets] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [form, setForm] = useState({ assetTag: "", name: "", category: "LAPTOP", serialNumber: "" });
  const [assignFor, setAssignFor] = useState(null); // asset being assigned
  const [assign, setAssign] = useState({ employeeId: "", conditionStatus: "GOOD", handoverNotes: "" });
  const [filter, setFilter] = useState("");

  const load = useCallback(async () => {
    try {
      setAssets(await getAssets());
      setError("");
    } catch (e) {
      setError(e.message);
    }
  }, []);

  useEffect(() => {
    queueMicrotask(load);
    queueMicrotask(() =>
      request(ENDPOINTS.employees)
        .then((d) => setEmployees(toList(d)))
        .catch(() => {})
    );
    const timer = setInterval(load, 15000); // keeps the list fresh
    return () => clearInterval(timer);
  }, [load]);

  const run = async (fn, okText) => {
    setBusy(true);
    setError("");
    try {
      await fn();
      setNotice(okText);
      await load();
      return true;
    } catch (e) {
      setError(e.message);
      return false;
    } finally {
      setBusy(false);
    }
  };

  const add = async (e) => {
    e.preventDefault();
    if (!form.assetTag.trim() || !form.name.trim()) return setError("Asset tag and name are required.");
    const ok = await run(
      () => createAsset({ ...form, assetTag: form.assetTag.trim(), name: form.name.trim(), status: "AVAILABLE" }),
      "Asset added."
    );
    if (ok) setForm({ assetTag: "", name: "", category: "LAPTOP", serialNumber: "" });
  };

  const doAssign = async (e) => {
    e.preventDefault();
    if (!assign.employeeId) return setError("Choose an employee.");
    const ok = await run(
      () => assignAsset(assignFor.id, { ...assign, employeeId: Number(assign.employeeId) }),
      `${assignFor.name} assigned.`
    );
    if (ok) {
      setAssignFor(null);
      setAssign({ employeeId: "", conditionStatus: "GOOD", handoverNotes: "" });
    }
  };

  const doReturn = (a) => run(() => returnAsset(a.id, { conditionStatus: "GOOD", handoverNotes: "Returned" }), `${a.name} marked returned.`);

  const empName = (id) => {
    const e = employees.find((x) => String(x.id) === String(id));
    return e ? `${e.firstName || ""} ${e.lastName || ""}`.trim() : id ? `Employee #${id}` : "-";
  };

  if (ready && !ROLES.includes(role)) {
    return (
      <MainLayout>
        <Alert type="warning" message="Only HR Admin and Super Admin can manage assets." />
      </MainLayout>
    );
  }

  const shown = assets.filter((a) => !filter || String(a.status).toUpperCase() === filter);

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">Assets</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">Add company assets, give them to employees and take them back.</p>
      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}
      {notice && <Alert type="success" message={notice} onClose={() => setNotice("")} className="mb-4" />}

      <form onSubmit={add} className="mb-5 grid gap-3 rounded-2xl border border-white/10 bg-white/[.03] p-4 sm:grid-cols-2 lg:grid-cols-5">
        <input aria-label="Asset tag" placeholder="Asset tag (LAP-001)" value={form.assetTag} onChange={(e) => setForm({ ...form, assetTag: e.target.value })} className={input} />
        <input aria-label="Asset name" placeholder="Name (MacBook Pro 14)" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} className={input} />
        <select aria-label="Category" value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })} className={input}>
          {["LAPTOP", "PHONE", "MONITOR", "ACCESSORY", "OTHER"].map((c) => <option key={c}>{c}</option>)}
        </select>
        <input aria-label="Serial number" placeholder="Serial number" value={form.serialNumber} onChange={(e) => setForm({ ...form, serialNumber: e.target.value })} className={input} />
        <button disabled={busy} className="inline-flex items-center justify-center gap-1 rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white disabled:opacity-50">
          <Plus size={15} /> Add asset
        </button>
      </form>

      <div className="mb-3 flex items-center gap-2">
        <label className="text-xs text-slate-400" htmlFor="asset-status">Status</label>
        <select id="asset-status" value={filter} onChange={(e) => setFilter(e.target.value)} className="rounded-lg border border-white/10 bg-slate-900 px-2 py-1.5 text-sm text-slate-100">
          <option value="">All</option>
          <option value="AVAILABLE">Available</option>
          <option value="ASSIGNED">Assigned</option>
        </select>
      </div>

      <div className="overflow-x-auto rounded-2xl border border-white/10">
        <table className="w-full min-w-[800px] text-left text-sm">
          <thead className="text-xs uppercase text-slate-400">
            <tr>{["Tag", "Name", "Category", "Serial", "Status", "Assigned to", "Action"].map((h) => <th key={h} className="px-4 py-3">{h}</th>)}</tr>
          </thead>
          <tbody>
            {shown.map((a) => {
              const assigned = String(a.status).toUpperCase() === "ASSIGNED";
              return (
                <tr key={a.id} className="border-t border-white/10">
                  <td className="px-4 py-3 text-slate-200">{a.assetTag}</td>
                  <td className="px-4 py-3 text-slate-200">{a.name}</td>
                  <td className="px-4 py-3 text-slate-300">{a.category}</td>
                  <td className="px-4 py-3 text-slate-300">{a.serialNumber || "-"}</td>
                  <td className="px-4 py-3">
                    <StatusBadge status={assigned ? "ASSIGNED" : "AVAILABLE"} label={assigned ? "Assigned" : String(a.status || "Available")} />
                  </td>
                  <td className="px-4 py-3 text-slate-300">{assigned ? a.assignedEmployeeName || empName(a.assignedEmployeeId) : "-"}</td>
                  <td className="whitespace-nowrap px-4 py-3">
                    {assigned ? (
                      <button type="button" disabled={busy} onClick={() => doReturn(a)} className="inline-flex items-center gap-1 rounded-full bg-white/10 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-40">
                        <Undo2 size={13} /> Mark returned
                      </button>
                    ) : (
                      <button type="button" disabled={busy} onClick={() => setAssignFor(a)} className="inline-flex items-center gap-1 rounded-full bg-sky-500 px-3 py-1.5 text-xs font-semibold text-white disabled:opacity-40">
                        <UserPlus size={13} /> Assign
                      </button>
                    )}
                  </td>
                </tr>
              );
            })}
            {shown.length === 0 && (
              <tr><td colSpan={7} className="px-4 py-10 text-center text-slate-400">No assets yet.</td></tr>
            )}
          </tbody>
        </table>
      </div>

      {assignFor && (
        <div role="dialog" aria-modal="true" aria-label="Assign asset" className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" onClick={() => setAssignFor(null)}>
          <form onSubmit={doAssign} onClick={(e) => e.stopPropagation()} className="w-full max-w-md space-y-3 rounded-2xl bg-[#111833] p-5">
            <h2 className="text-base font-semibold text-slate-100">Assign {assignFor.name}</h2>
            <label className="block text-xs text-slate-400">Employee
              <select value={assign.employeeId} onChange={(e) => setAssign({ ...assign, employeeId: e.target.value })} className={`${input} mt-1`}>
                <option value="">Choose...</option>
                {employees.map((e) => (
                  <option key={e.id} value={e.id}>{`${e.firstName || ""} ${e.lastName || ""}`.trim()} ({e.employeeCode || e.id})</option>
                ))}
              </select>
            </label>
            <label className="block text-xs text-slate-400">Condition
              <select value={assign.conditionStatus} onChange={(e) => setAssign({ ...assign, conditionStatus: e.target.value })} className={`${input} mt-1`}>
                {CONDITIONS.map((c) => <option key={c}>{c}</option>)}
              </select>
            </label>
            <label className="block text-xs text-slate-400">Notes
              <input value={assign.handoverNotes} onChange={(e) => setAssign({ ...assign, handoverNotes: e.target.value })} className={`${input} mt-1`} placeholder="Optional" />
            </label>
            <div className="flex justify-end gap-2 pt-1">
              <button type="button" onClick={() => setAssignFor(null)} className="rounded-full bg-white/10 px-5 py-2 text-sm text-slate-200">Cancel</button>
              <button disabled={busy} className="rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white disabled:opacity-50">Assign</button>
            </div>
          </form>
        </div>
      )}
    </MainLayout>
  );
}
