"use client";

// S-44  Department & Designation master data (HR): list, add, rename, delete.
// API: GET/POST /api/v1/departments, /api/v1/designations   PUT/DELETE .../{id}
import { useCallback, useEffect, useRef, useState } from "react";
import { Pencil, Trash2, Check, X } from "lucide-react";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import { useSession } from "@/services/features/utils/useSession";
import { listMaster, saveMaster, deleteMaster, isNotReady } from "@/services/hrAdminService";

const inputClass =
  "w-full rounded-xl border border-white/10 bg-slate-900/60 px-4 py-2.5 text-sm text-white outline-none placeholder:text-slate-500 focus:border-sky-500";

function MasterList({ kind, title, hint }) {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(true);
  const [msg, setMsg] = useState({ type: "", text: "" });
  const [name, setName] = useState("");
  const [editId, setEditId] = useState(null);
  const [editName, setEditName] = useState("");
  const [saving, setSaving] = useState(false);
  const busy = useRef(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setItems(await listMaster(kind));
      setMsg({ type: "", text: "" });
    } catch (err) {
      setItems([]);
      setMsg({ type: isNotReady(err) ? "warning" : "error", text: isNotReady(err) ? `The ${title} API is not available on the backend yet.` : err.message });
    }
    setLoading(false);
  }, [kind, title]);

  useEffect(() => {
    queueMicrotask(load);
  }, [load]);

  const run = async (fn, okText) => {
    try {
      await fn();
      setMsg({ type: "success", text: okText });
      await load();
      return true;
    } catch (err) {
      setMsg({ type: isNotReady(err) ? "warning" : "error", text: isNotReady(err) ? `The backend does not support this action for ${title} yet.` : err.message });
      return false;
    }
  };

  const add = async (e) => {
    e.preventDefault();
    if (busy.current) return; // ignore a second click while the first one is saving
    const v = name.trim();
    if (v.length < 2) return setMsg({ type: "error", text: "Enter at least 2 characters." });
    if (items.some((i) => i.name.toLowerCase() === v.toLowerCase())) return setMsg({ type: "error", text: `${v} already exists.` });
    busy.current = true;
    setSaving(true);
    try {
      if (await run(() => saveMaster(kind, { name: v, code: "" }), `${v} added.`)) setName("");
    } finally {
      busy.current = false;
      setSaving(false);
    }
  };

  const rename = async (item) => {
    const v = editName.trim();
    if (v.length < 2) return setMsg({ type: "error", text: "Enter at least 2 characters." });
    if (await run(() => saveMaster(kind, { ...item, name: v }), "Saved.")) setEditId(null);
  };

  const remove = async (item) => {
    if (!window.confirm(`Delete "${item.name}"? If employees or designations still use it, the system will refuse and tell you why.`)) return;
    await run(() => deleteMaster(kind, item.id), `${item.name} deleted.`);
  };

  return (
    <section className="rounded-2xl border border-white/10 bg-white/5 p-5">
      <h2 className="text-lg font-semibold text-slate-100">{title}</h2>
      <p className="mb-4 text-xs text-slate-400">{hint}</p>
      {msg.text && <div className="mb-3"><Alert type={msg.type} message={msg.text} /></div>}

      <form onSubmit={add} className="mb-4 flex gap-2">
        <input aria-label="Name" value={name} onChange={(e) => setName(e.target.value)} placeholder={`New ${title.toLowerCase().replace(/s$/, "")} name`} className={inputClass} />
        <button disabled={saving} className="shrink-0 rounded-full bg-sky-500 px-5 text-sm font-semibold text-white hover:bg-sky-400 disabled:cursor-not-allowed disabled:opacity-70">{saving ? "Adding..." : "Add"}</button>
      </form>

      <ul className="divide-y divide-white/10 rounded-xl border border-white/10">
        {loading && <li className="px-4 py-6 text-center text-sm text-slate-400">Loading...</li>}
        {!loading && items.length === 0 && <li className="px-4 py-6 text-center text-sm text-slate-400">Nothing added yet.</li>}
        {items.map((it) => (
          <li key={it.id ?? it.name} className="flex items-center gap-2 px-4 py-2.5 text-sm">
            {editId === it.id ? (
              <>
                <input aria-label="Edit name" value={editName} onChange={(e) => setEditName(e.target.value)} className={inputClass} autoFocus />
                <button onClick={() => rename(it)} className="rounded-lg bg-green-500/15 p-2 text-green-300" aria-label="Save"><Check size={14} /></button>
                <button onClick={() => setEditId(null)} className="rounded-lg bg-slate-800 p-2 text-slate-300" aria-label="Cancel"><X size={14} /></button>
              </>
            ) : (
              <>
                <span className="flex-1 text-slate-100">{it.name}</span>
                <button onClick={() => { setEditId(it.id); setEditName(it.name); }} className="rounded-lg bg-slate-800 p-2 text-slate-300 hover:bg-white/10" aria-label="Rename"><Pencil size={14} /></button>
                <button onClick={() => remove(it)} className="rounded-lg bg-red-500/10 p-2 text-red-300 hover:bg-red-500/20" aria-label="Delete"><Trash2 size={14} /></button>
              </>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}

export default function MasterDataPage() {
  const { role, ready } = useSession();
  if (!ready) return null;
  const allowed = ["SUPER_ADMIN", "HR_ADMIN"].includes(role);

  return (
    <MainLayout>
      <div className="mb-6">
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">Master Data</h1>
        <p className="mt-3 text-sm text-slate-400">Departments and designations used in the Add Employee form and filters.</p>
      </div>
      {allowed ? (
        <div className="grid gap-6 lg:grid-cols-2">
          <MasterList kind="departments" title="Departments" hint="e.g. Engineering, Finance, HR" />
          <MasterList kind="designations" title="Designations" hint="e.g. Software Engineer, HR Executive" />
        </div>
      ) : (
        <Alert type="error" message="Only Super Admin and HR Admin can manage master data." />
      )}
    </MainLayout>
  );
}