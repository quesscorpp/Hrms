"use client";

// S-41  Leave Policy Manager (HR): list, add, edit, delete leave types.
// API: GET/POST /api/v1/leave/policies   PUT/DELETE /api/v1/leave/policies/{id}
import { useCallback, useEffect, useState } from "react";
import { Plus, Pencil, Trash2, X } from "lucide-react";
import MainLayout from "../../components/MainLayout";
import Alert from "../../components/common/Alert";
import { useSession } from "@/services/features/utils/useSession";
import { listPolicies, savePolicy, deletePolicy, isNotReady } from "@/services/hrAdminService";

const EMPTY = { id: null, name: "", code: "", totalDays: "12", carryForward: false, maxCarryForward: "0", requiresAttachment: false, paid: true };

const inputClass =
  "w-full rounded-xl border border-white/10 bg-slate-900/60 px-4 py-2.5 text-sm text-white outline-none placeholder:text-slate-500 focus:border-sky-500";

export default function LeavePoliciesPage() {
  const { role, ready } = useSession();
  const allowed = ["SUPER_ADMIN", "HR_ADMIN"].includes(role);

  const [policies, setPolicies] = useState([]);
  const [loading, setLoading] = useState(true);
  const [msg, setMsg] = useState({ type: "", text: "" });
  const [editing, setEditing] = useState(null); // policy object or null
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setPolicies(await listPolicies());
      setMsg({ type: "", text: "" });
    } catch (err) {
      setPolicies([]);
      setMsg({
        type: isNotReady(err) ? "warning" : "error",
        text: isNotReady(err) ? "The Leave Policy API is not available on the backend yet." : err.message,
      });
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    if (!allowed) return;
    queueMicrotask(load);
  }, [allowed, load]);

  const submit = async (e) => {
    e.preventDefault();
    const n = Number(editing.totalDays);
    if (editing.name.trim().length < 2) return setFormError("Enter the leave type name.");
    if (!Number.isInteger(n) || n < 0 || n > 365) return setFormError("Days per year must be a whole number from 0 to 365.");
    if (editing.carryForward && !(Number(editing.maxCarryForward) >= 0)) return setFormError("Enter the carry forward limit.");
    setSaving(true);
    setFormError("");
    try {
      await savePolicy(editing);
      setEditing(null);
      setMsg({ type: "success", text: "Leave policy saved." });
      await load();
    } catch (err) {
      setFormError(isNotReady(err) ? "The backend does not support saving leave policies yet. Ask Naresh to add POST / PUT /api/v1/leave/policies." : err.message);
    }
    setSaving(false);
  };

  const remove = async (p) => {
    if (!window.confirm(`Delete the leave policy "${p.name}"?`)) return;
    try {
      await deletePolicy(p.id);
      setMsg({ type: "success", text: `${p.name} deleted.` });
      await load();
    } catch (err) {
      setMsg({ type: "error", text: isNotReady(err) ? "The backend does not support deleting leave policies yet." : err.message });
    }
  };

  if (!ready) return null;

  return (
    <MainLayout>
      <div className="mb-6 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">Leave Policies</h1>
          <p className="mt-3 text-sm text-slate-400">Define leave types, yearly days and carry forward rules.</p>
        </div>
        {allowed && (
          <button onClick={() => { setFormError(""); setEditing({ ...EMPTY }); }} className="flex items-center justify-center gap-2 rounded-full bg-sky-500 px-5 py-2.5 text-sm font-semibold text-white hover:bg-sky-400">
            <Plus size={16} /> Add policy
          </button>
        )}
      </div>

      {!allowed && <Alert type="error" message="Only Super Admin and HR Admin can manage leave policies." />}
      {msg.text && <div className="mb-4"><Alert type={msg.type} message={msg.text} /></div>}

      {allowed && (
        <div className="overflow-x-auto rounded-2xl border border-white/10 bg-white/5">
          <table className="min-w-full text-left text-sm">
            <thead className="text-xs uppercase text-slate-400">
              <tr>
                <th className="px-4 py-3">Leave type</th>
                <th className="px-4 py-3">Days / year</th>
                <th className="px-4 py-3">Carry forward</th>
                <th className="px-4 py-3">Paid</th>
                <th className="px-4 py-3">Needs document</th>
                <th className="px-4 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/10">
              {loading && <tr><td colSpan={6} className="px-4 py-8 text-center text-slate-400">Loading...</td></tr>}
              {!loading && policies.length === 0 && <tr><td colSpan={6} className="px-4 py-8 text-center text-slate-400">No leave policies yet.</td></tr>}
              {policies.map((p) => (
                <tr key={p.id ?? p.code} className="hover:bg-white/5">
                  <td className="px-4 py-3 font-medium text-slate-100">{p.name}<span className="ml-2 text-xs text-slate-500">{p.code}</span></td>
                  <td className="px-4 py-3 text-slate-300">{p.totalDays}</td>
                  <td className="px-4 py-3 text-slate-300">{p.carryForward ? `Yes (max ${p.maxCarryForward})` : "No"}</td>
                  <td className="px-4 py-3 text-slate-300">{p.paid ? "Paid" : "Unpaid"}</td>
                  <td className="px-4 py-3 text-slate-300">{p.requiresAttachment ? "Yes" : "No"}</td>
                  <td className="whitespace-nowrap px-4 py-3 text-right">
                    <button onClick={() => { setFormError(""); setEditing({ ...p, totalDays: String(p.totalDays), maxCarryForward: String(p.maxCarryForward) }); }} className="mr-2 rounded-lg bg-slate-800 p-2 text-slate-300 hover:bg-white/10" aria-label="Edit"><Pencil size={14} /></button>
                    <button onClick={() => remove(p)} className="rounded-lg bg-red-500/10 p-2 text-red-300 hover:bg-red-500/20" aria-label="Delete"><Trash2 size={14} /></button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {editing && (
        <div className="fixed inset-0 z-[80] flex items-center justify-center bg-black/60 px-4 backdrop-blur-sm" onClick={() => !saving && setEditing(null)}>
          <form role="dialog" aria-modal="true" aria-label="Leave policy" onSubmit={submit} onClick={(e) => e.stopPropagation()} className="max-h-[92vh] w-full max-w-md overflow-y-auto rounded-2xl border border-white/10 bg-[#0b1020] p-6 shadow-2xl">
            <div className="mb-4 flex items-start justify-between">
              <h3 className="text-lg font-semibold text-slate-100">{editing.id ? "Edit policy" : "Add policy"}</h3>
              <button type="button" onClick={() => setEditing(null)} className="rounded-full p-2 text-slate-400 hover:bg-white/10" aria-label="Close"><X size={18} /></button>
            </div>
            <div className="space-y-4">
              <div>
                <label className="mb-1.5 block text-xs text-slate-400">Leave type name</label>
                <input aria-label="Leave type name" value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })} placeholder="Casual Leave" className={inputClass} />
              </div>
              <div>
                <label className="mb-1.5 block text-xs text-slate-400">Days per year</label>
                <input aria-label="Days per year" type="number" min={0} max={365} value={editing.totalDays} onChange={(e) => setEditing({ ...editing, totalDays: e.target.value })} className={inputClass} />
              </div>
              <label className="flex items-center gap-3 text-sm text-slate-200">
                <input type="checkbox" checked={editing.carryForward} onChange={(e) => setEditing({ ...editing, carryForward: e.target.checked })} /> Allow carry forward
              </label>
              {editing.carryForward && (
                <div>
                  <label className="mb-1.5 block text-xs text-slate-400">Maximum days carried forward</label>
                  <input aria-label="Maximum days carried forward" type="number" min={0} value={editing.maxCarryForward} onChange={(e) => setEditing({ ...editing, maxCarryForward: e.target.value })} className={inputClass} />
                </div>
              )}
              <label className="flex items-center gap-3 text-sm text-slate-200">
                <input type="checkbox" checked={editing.paid} onChange={(e) => setEditing({ ...editing, paid: e.target.checked })} /> Paid leave
              </label>
              <label className="flex items-center gap-3 text-sm text-slate-200">
                <input type="checkbox" checked={editing.requiresAttachment} onChange={(e) => setEditing({ ...editing, requiresAttachment: e.target.checked })} /> Needs a document (medical certificate)
              </label>
            </div>
            {formError && <p className="mt-3 text-sm text-red-400">{formError}</p>}
            <div className="mt-5 flex justify-end gap-3">
              <button type="button" onClick={() => setEditing(null)} disabled={saving} className="rounded-full bg-slate-700/40 px-5 py-2.5 text-sm text-slate-300 hover:bg-slate-700/70">Cancel</button>
              <button type="submit" disabled={saving} className="rounded-full bg-sky-500 px-6 py-2.5 text-sm font-semibold text-white hover:bg-sky-400 disabled:opacity-50">{saving ? "Saving..." : "Save"}</button>
            </div>
          </form>
        </div>
      )}
    </MainLayout>
  );
}
