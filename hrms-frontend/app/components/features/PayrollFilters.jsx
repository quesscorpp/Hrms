"use client";

// T-27  Filters of the payroll history: Status, Department and Salary range (the Month and the
// search box are in the page header). All filters work together.
export const EMPTY_FILTERS = { status: "ALL", department: "ALL", minNet: "", maxNet: "" };

export const STATUS_OPTIONS = [
  { value: "ALL", label: "All statuses" },
  { value: "ADJUSTED", label: "Adjusted" },
  { value: "APPROVED", label: "Approved (review mark)" },
  { value: "REJECTED", label: "Rejected (review mark)" },
  { value: "PENDING", label: "Pending review" },
];

export const countActiveFilters = (f) =>
  (f.status !== "ALL" ? 1 : 0) + (f.department !== "ALL" ? 1 : 0) + (f.minNet !== "" ? 1 : 0) + (f.maxNet !== "" ? 1 : 0);

// rows: the table rows, marks: { [rowId]: "APPROVED" | "REJECTED" }
// useNet = false (HR roles): the salary range works on Gross Pay, Net Pay is masked (S-25)
export const applyFilters = (rows, f, marks, useNet = true) =>
  rows.filter((r) => {
    if (f.department !== "ALL" && r.department !== f.department) return false;
    if (f.minNet !== "" && r[useNet ? "net" : "gross"] < Number(f.minNet)) return false;
    if (f.maxNet !== "" && r[useNet ? "net" : "gross"] > Number(f.maxNet)) return false;
    const mark = marks[r.id];
    if (f.status === "ADJUSTED" && !r.adjusted) return false;
    if (f.status === "APPROVED" && mark !== "APPROVED") return false;
    if (f.status === "REJECTED" && mark !== "REJECTED") return false;
    if (f.status === "PENDING" && mark) return false;
    return true;
  });

export default function PayrollFilters({ filters, onChange, departments, shown, total, showNetRange = true }) {
  const active = countActiveFilters(filters);
  const field =
    "rounded-lg border border-white/15 bg-transparent px-3 py-2 text-sm text-slate-100 outline-none focus:ring-2 focus:ring-sky-500";
  const set = (patch) => onChange({ ...filters, ...patch });

  return (
    <div className="mb-4 flex flex-wrap items-end gap-3 rounded-xl border border-white/10 bg-white/5 p-3">
      <div>
        <label className="mb-1 block text-xs text-slate-400">Status</label>
        <select aria-label="Status" value={filters.status} onChange={(e) => set({ status: e.target.value })} className={field}>
          {STATUS_OPTIONS.map((o) => (
            <option key={o.value} value={o.value} className="text-black">{o.label}</option>
          ))}
        </select>
      </div>
      <div>
        <label className="mb-1 block text-xs text-slate-400">Department</label>
        <select aria-label="Department" value={filters.department} onChange={(e) => set({ department: e.target.value })} className={field}>
          <option value="ALL" className="text-black">All departments</option>
          {departments.map((d) => (
            <option key={d} value={d} className="text-black">{d}</option>
          ))}
        </select>
      </div>
      <div>
        <label className="mb-1 block text-xs text-slate-400">{showNetRange ? "Net pay from (₹)" : "Gross pay from (₹)"}</label>
        <input aria-label="Min net" type="number" min="0" value={filters.minNet} onChange={(e) => set({ minNet: e.target.value })} className={`${field} w-32`} />
      </div>
      <div>
        <label className="mb-1 block text-xs text-slate-400">{showNetRange ? "Net pay to (₹)" : "Gross pay to (₹)"}</label>
        <input aria-label="Max net" type="number" min="0" value={filters.maxNet} onChange={(e) => set({ maxNet: e.target.value })} className={`${field} w-32`} />
      </div>
      <button
        onClick={() => onChange(EMPTY_FILTERS)}
        disabled={active === 0}
        className="rounded-lg bg-slate-800 px-3 py-2 text-sm text-slate-300 hover:bg-white/10 disabled:opacity-50"
      >
        Clear filters{active > 0 ? ` (${active})` : ""}
      </button>
      <span className="ml-auto text-xs text-slate-400">
        Showing {shown} of {total}
      </span>
    </div>
  );
}
