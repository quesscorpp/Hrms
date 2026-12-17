"use client";

// T-5.1  My Assets (employee self-service): grid of the assets assigned to me, with condition and handover date.
import { useCallback, useEffect, useMemo, useState } from "react";
import { Laptop, Smartphone, Monitor, Package, Headphones } from "lucide-react";
import Alert from "./Alert.jsx";
import { CardGridSkeleton } from "../Skeleton.js";
import { getMyAssets } from "../../../services/essWorkflowService.js";
import { formatDate } from "../../../services/api.js";

const ICONS = { LAPTOP: Laptop, PHONE: Smartphone, MONITOR: Monitor, ACCESSORY: Headphones };
const CONDITION = {
  NEW: "bg-sky-500/15 text-sky-300",
  GOOD: "bg-green-500/15 text-green-300",
  FAIR: "bg-yellow-500/15 text-yellow-300",
  DAMAGED: "bg-red-500/15 text-red-300",
};
const STATUS_LABEL = { ASSIGNED: "Assigned", PENDING_HANDOVER: "Handover pending", RETURNED: "Returned", AVAILABLE: "Returned" };

export default function MyAssets({ employeeId }) {
  const [assets, setAssets] = useState([]);
  const [loading, setLoading] = useState(Boolean(employeeId));
  const [error, setError] = useState("");
  const [query, setQuery] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      setAssets(await getMyAssets(employeeId));
    } catch (e) {
      setError(e.message || "Could not load your assets.");
    }
    setLoading(false);
  }, [employeeId]);

  useEffect(() => {
    if (employeeId) queueMicrotask(load);
  }, [employeeId, load]);

  const shown = useMemo(() => {
    const q = query.trim().toLowerCase();
    return assets.filter((a) => !q || [a.name, a.assetTag, a.category, a.serialNumber].some((v) => String(v || "").toLowerCase().includes(q)));
  }, [assets, query]);

  if (!employeeId) {
    return <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-6 text-center text-sm text-slate-400">Your login is not linked to an employee record, so no assets can be shown.</p>;
  }

  return (
    <div>
      <Alert type="error" message={error} />
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="w-full sm:w-72">
          <label htmlFor="asset-search" className="sr-only">Search my assets</label>
          <input id="asset-search" type="search" value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search by name, tag or serial"
            className="w-full rounded-lg border border-white/15 bg-transparent px-3 py-2 text-sm text-slate-100 outline-none focus:ring-2 focus:ring-sky-500" />
        </div>
        <p className="text-sm text-slate-400" aria-live="polite">{loading ? "" : `${shown.length} asset${shown.length === 1 ? "" : "s"}`}</p>
      </div>

      {loading && <CardGridSkeleton cards={3} label="Loading your assets" />}

      {!loading && !error && shown.length === 0 && (
        <div className="rounded-xl border border-white/10 px-4 py-12 text-center">
          <p className="text-3xl" aria-hidden="true">💻</p>
          <p className="mt-2 font-semibold text-slate-300">{assets.length ? "No assets match your search" : "No assets assigned to you"}</p>
          <p className="text-sm text-slate-400">Laptops, phones and other equipment given to you will appear here.</p>
        </div>
      )}

      {!loading && shown.length > 0 && (
        <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {shown.map((a) => {
            const Icon = ICONS[String(a.category).toUpperCase()] || Package;
            const cond = String(a.conditionStatus || "GOOD").toUpperCase();
            return (
              <li key={a.id} className="rounded-2xl border border-white/10 bg-white/5 p-4">
                <div className="mb-3 flex items-start gap-3">
                  <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-sky-500/10 text-sky-300"><Icon size={20} aria-hidden="true" /></span>
                  <div className="min-w-0 flex-1">
                    <h3 className="truncate font-semibold text-slate-100">{a.name}</h3>
                    <p className="text-xs text-slate-400">{a.assetTag} · {a.category}</p>
                  </div>
                </div>
                <dl className="grid grid-cols-2 gap-x-3 gap-y-2 text-sm">
                  <div><dt className="text-xs text-slate-400">Condition</dt>
                    <dd><span className={`inline-block rounded-full px-2.5 py-0.5 text-xs font-medium ${CONDITION[cond] || CONDITION.GOOD}`}>{cond}</span></dd></div>
                  <div><dt className="text-xs text-slate-400">Handover date</dt>
                    <dd className="text-slate-200">{a.assignedAt ? formatDate(a.assignedAt) : "—"}</dd></div>
                  <div><dt className="text-xs text-slate-400">Status</dt>
                    <dd className="text-slate-200">{STATUS_LABEL[String(a.status).toUpperCase()] || a.status}</dd></div>
                  <div><dt className="text-xs text-slate-400">Serial no.</dt>
                    <dd className="truncate text-slate-200">{a.serialNumber || "—"}</dd></div>
                </dl>
                {a.handoverNotes && <p className="mt-3 rounded-lg bg-white/5 px-3 py-2 text-xs text-slate-300">Note: {a.handoverNotes}</p>}
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
