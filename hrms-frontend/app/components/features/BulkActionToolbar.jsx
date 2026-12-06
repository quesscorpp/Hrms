"use client";

// T-23  Bulk action toolbar of the Payroll Preview table.
// Shown only when at least one row is ticked.
//   Recalculate Selected : REAL - every ticked employee is recalculated by the server (calculate-single)
//                          and the result is saved through the adjust API. Disabled when the payroll is locked.
//   Approve / Reject Selected : the backend has no per-employee approval API yet, so these set a
//                          review mark (kept in this browser for the month). The month itself is
//                          approved with the batch "Approve" button on the Processing page.
export default function BulkActionToolbar({
  count,
  busy,
  progress,
  locked = false, // NEW: pass the same "locked" value you give to PayrollDraftTable
  onApprove,
  onReject,
  onRecalculate,
  onClear,
}) {
  if (count === 0) return null;
  const btn = "rounded-lg px-3 py-1.5 text-xs font-semibold disabled:cursor-not-allowed disabled:opacity-50";
  return (
    <div
      role="toolbar"
      aria-label="Bulk actions"
      aria-busy={busy}
      className="mb-3 flex flex-wrap items-center gap-2 rounded-xl border border-sky-500/30 bg-sky-500/10 px-4 py-3 text-sm"
    >
      <span className="mr-2 font-semibold text-sky-200">{count} selected</span>
      <button onClick={onApprove} disabled={busy} className={`${btn} bg-green-600 text-white hover:bg-green-700`}>
        Approve Selected
      </button>
      <button onClick={onReject} disabled={busy} className={`${btn} bg-red-600 text-white hover:bg-red-700`}>
        Reject Selected
      </button>
      <button
        onClick={onRecalculate}
        disabled={busy || locked}
        title={locked ? "This payroll is locked" : undefined}
        className={`${btn} bg-sky-600 text-white hover:bg-sky-700`}
      >
        {busy && progress ? `Recalculating ${progress.done}/${progress.total}...` : "Recalculate Selected"}
      </button>
      <button onClick={onClear} disabled={busy} className={`${btn} ml-auto bg-slate-800 text-slate-300 hover:bg-white/10`}>
        Clear selection
      </button>
    </div>
  );
}