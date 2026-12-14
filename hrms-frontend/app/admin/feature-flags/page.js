"use client";

// S-9.1  Feature flags per organization (SUPER_ADMIN only)
// Switch = PUT /organizations/{id}/feature-flags/{key}. After a successful save we fire the
// "hrms-feature-flags-updated" event; the sidebar of that tenant reloads its flags at once
// (and every 15 s anyway), so the module appears/disappears with NO page refresh.
import { useEffect, useState } from "react";
import MainLayout from "../../components/MainLayout";
import Alert from "../../components/common/Alert";
import { getOrgFlags, setOrgFlag } from "@/services/workflowService";
import { FLAGS_EVENT } from "@/services/featureFlags";
import { useSession } from "@/services/features/utils/useSession";

export default function FeatureFlagsPage() {
  const { role, ready } = useSession();
  const [orgId, setOrgId] = useState("1");
  const [flags, setFlags] = useState([]);
  const [error, setError] = useState("");
  const [busyKey, setBusyKey] = useState("");

  const load = async (id = orgId) => {
    if (!String(id).trim()) return setError("Enter an organization ID.");
    try {
      setFlags(await getOrgFlags(id));
      setError("");
    } catch (e) {
      setFlags([]);
      setError(e.message);
    }
  };

  useEffect(() => {
    try {
      const user = JSON.parse(localStorage.getItem("user") || "{}");
      const id = user.organizationId ?? 1;
      queueMicrotask(() => {
        setOrgId(String(id));
        getOrgFlags(id).then(setFlags).catch((e) => setError(e.message));
      });
    } catch {
      /* keep default 1 */
    }
  }, []);

  const toggle = async (f) => {
    const next = !f.enabled;
    setBusyKey(f.flagKey);
    setFlags((list) => list.map((x) => (x.flagKey === f.flagKey ? { ...x, enabled: next } : x))); // instant
    try {
      await setOrgFlag(orgId, f.flagKey, next);
      window.dispatchEvent(new CustomEvent(FLAGS_EVENT));
      setError("");
    } catch (e) {
      setFlags((list) => list.map((x) => (x.flagKey === f.flagKey ? { ...x, enabled: !next } : x))); // roll back
      setError(e.message);
    } finally {
      setBusyKey("");
    }
  };

  if (ready && role !== "SUPER_ADMIN") {
    return (
      <MainLayout>
        <Alert type="warning" message="Only the Super Admin can change feature flags." />
      </MainLayout>
    );
  }

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">Feature flags</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">Turn modules on or off for one organization. Users see the change within seconds.</p>
      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}

      <div className="mb-5 flex flex-wrap items-end gap-3">
        <label className="text-xs text-slate-400">
          Organization ID
          <input
            value={orgId}
            onChange={(e) => setOrgId(e.target.value)}
            className="mt-1 block w-40 rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm text-slate-100"
          />
        </label>
        <button type="button" onClick={() => load()} className="rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white">
          Load flags
        </button>
      </div>

      <div className="space-y-2">
        {flags.map((f) => (
          <div key={f.flagKey} className="flex items-center justify-between gap-4 rounded-2xl border border-white/10 bg-white/[.03] p-4">
            <div>
              <p className="font-medium text-slate-100">{f.displayName || f.flagKey}</p>
              <p className="text-xs text-slate-400">{f.description || f.flagKey}</p>
            </div>
            <button
              type="button"
              role="switch"
              aria-checked={!!f.enabled}
              aria-label={`${f.displayName || f.flagKey} ${f.enabled ? "on" : "off"}`}
              disabled={busyKey === f.flagKey}
              onClick={() => toggle(f)}
              className={`relative h-7 w-12 shrink-0 rounded-full transition ${f.enabled ? "bg-green-500" : "bg-slate-600"} disabled:opacity-50`}
            >
              <span className={`absolute top-0.5 h-6 w-6 rounded-full bg-white transition-all ${f.enabled ? "left-[22px]" : "left-0.5"}`} />
            </button>
          </div>
        ))}
        {flags.length === 0 && !error && <p className="py-8 text-center text-sm text-slate-400">No flags loaded.</p>}
      </div>
    </MainLayout>
  );
}
