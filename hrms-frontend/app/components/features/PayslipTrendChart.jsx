"use client";

// T-26  Small net-pay chart (last 6 payslips). Pure CSS, so it resizes on any phone without a chart library.
import { formatMoney } from "../../../services/features/utils/salaryHelpers.js";
import { shortMonth } from "../../../services/features/utils/payslipMath.js";

export default function PayslipTrendChart({ payslips }) {
  const data = [...payslips].slice(0, 6).reverse(); // oldest -> newest
  if (data.length < 2) return null;
  const max = Math.max(1, ...data.map((p) => p.net));

  return (
    <div className="mb-5 rounded-xl border border-white/10 bg-white/5 p-4">
      <p className="mb-3 text-xs font-semibold uppercase tracking-wide text-slate-400">Net pay - last {data.length} months</p>
      <div className="flex h-36 items-end gap-2 sm:gap-4" role="img" aria-label="Net pay of the last months">
        {data.map((p) => (
          <div key={p.id} className="flex min-w-0 flex-1 flex-col items-center justify-end">
            <span className="mb-1 max-w-full truncate text-[10px] text-slate-300 sm:text-xs">{formatMoney(p.net)}</span>
            <div className="w-full rounded-t-md bg-sky-500" style={{ height: `${Math.max(4, (p.net / max) * 100)}px`, maxHeight: "100px" }} />
            <span className="mt-1 text-[10px] text-slate-400 sm:text-xs">{shortMonth(p.month).split(" ")[0]}</span>
          </div>
        ))}
      </div>
    </div>
  );
}
