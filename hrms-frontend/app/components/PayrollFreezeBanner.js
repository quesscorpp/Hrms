"use client";

// S-4.1  Prominent warning banner for the Payroll Freeze flag.
// Use:  <PayrollFreezeBanner onChange={setFrozen} />   then   disabled={frozen}  on the "Process Payroll" button.
import { useCallback, useEffect, useState } from "react";
import { Lock, Unlock } from "lucide-react";
import { getFreeze, setFreeze } from "@/services/payrollFreezeService";

const CAN_TOGGLE = ["HR_ADMIN", "FINANCE_ADMIN", "SUPER_ADMIN"];

export default function PayrollFreezeBanner({ onChange }) {
  const [freeze, setFreezeState] = useState(null);
  const [reason, setReason] = useState("");
  const [asking, setAsking] = useState(false); // the "why freeze?" box is open
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [canToggle, setCanToggle] = useState(false);

  const apply = useCallback(
    (f) => {
      setFreezeState(f);
      if (onChange) onChange(f.enabled);
    },
    [onChange]
  );

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(async () => {
      try {
        const user = JSON.parse(localStorage.getItem("user") || "{}");
        const role = user.role && typeof user.role === "object" ? user.role.name : user.role;
        setCanToggle(CAN_TOGGLE.includes(role));
      } catch {
        setCanToggle(false);
      }
      try {
        apply(await getFreeze());
      } catch (err) {
        setError(err.message || "Could not read the payroll freeze status.");
      }
    });
  }, [apply]);

  const change = async (enabled) => {
    if (enabled && !reason.trim()) {
      setError("Please write the reason for the freeze.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      apply(await setFreeze(enabled, reason.trim()));
      setAsking(false);
      setReason("");
    } catch (err) {
      setError(err.message || "Could not change the freeze.");
    } finally {
      setBusy(false);
    }
  };

  if (!freeze && !error) return null;

  // ---- ON: big red banner ----
  if (freeze?.enabled) {
    return (
      <div role="alert" className="mb-5 rounded-2xl border border-red-500/40 bg-red-500/10 p-4">
        <div className="flex flex-wrap items-center gap-3">
          <Lock size={20} className="shrink-0 text-red-300" aria-hidden="true" />
          <div className="min-w-0 flex-1">
            <p className="font-semibold text-red-200">Payroll is FROZEN. Processing is disabled.</p>
            <p className="text-sm text-red-300/90">
              Attendance and salary structure edits are blocked.
              {freeze.reason && <> Reason: {freeze.reason}.</>}
              {freeze.updatedBy && <> Set by {freeze.updatedBy}.</>}
            </p>
          </div>
          {canToggle && (
            <button
              type="button"
              onClick={() => change(false)}
              disabled={busy}
              className="flex items-center gap-2 rounded-full bg-white/10 px-4 py-2 text-sm font-medium text-white hover:bg-white/20 disabled:opacity-50"
            >
              <Unlock size={15} aria-hidden="true" /> {busy ? "Working..." : "Unfreeze payroll"}
            </button>
          )}
        </div>
        {error && <p className="mt-2 text-sm text-red-200">{error}</p>}
      </div>
    );
  }

  // ---- OFF: small bar, with a button to freeze ----
  return (
    <div className="mb-5 rounded-xl border border-white/10 bg-white/5 px-4 py-3 text-sm text-slate-300">
      <div className="flex flex-wrap items-center gap-3">
        <span className="flex-1">Payroll freeze is OFF.</span>
        {canToggle && !asking && (
          <button
            type="button"
            onClick={() => setAsking(true)}
            className="rounded-full bg-red-500/15 px-4 py-1.5 text-xs font-medium text-red-300 hover:bg-red-500/25"
          >
            Freeze payroll
          </button>
        )}
      </div>
      {asking && (
        <div className="mt-3 flex flex-wrap items-center gap-2">
          <input
            type="text"
            aria-label="Reason for the payroll freeze"
            placeholder="Reason, for example: December payroll in progress"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            className="min-w-60 flex-1 rounded-xl border border-white/10 bg-slate-900/60 px-3 py-2 text-sm text-white outline-none focus:border-sky-500"
          />
          <button
            type="button"
            onClick={() => change(true)}
            disabled={busy}
            className="rounded-full bg-red-500 px-4 py-2 text-xs font-semibold text-white hover:bg-red-400 disabled:opacity-50"
          >
            {busy ? "Working..." : "Confirm freeze"}
          </button>
          <button
            type="button"
            onClick={() => { setAsking(false); setError(""); }}
            className="rounded-full bg-white/5 px-4 py-2 text-xs text-slate-300 hover:bg-white/10"
          >
            Cancel
          </button>
        </div>
      )}
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
    </div>
  );
}
