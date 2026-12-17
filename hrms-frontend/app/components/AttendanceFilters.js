
"use client";

import { Search, X, RotateCcw, Calendar } from "lucide-react";
import { STATUSES, toISODate, addDays } from "@/services/attendanceService";

const inputClass =
  "w-full rounded-xl border border-white/10 bg-slate-900/60 px-4 py-2.5 text-sm text-white outline-none placeholder:text-slate-500 focus:border-sky-500";

const DEFAULT_FILTERS = {
  search: "",
  from: "",
  to: "",
  department: "",
  status: "",
};

export default function AttendanceFilters({
  value = DEFAULT_FILTERS,
  onChange = () => {},
  departments = [],
  onReset = () => {},
  error = "",
}) {
  // Also protect against an explicitly passed null value.
  const filters = {
    ...DEFAULT_FILTERS,
    ...(value && typeof value === "object" ? value : {}),
  };

  const set = (patch) => onChange({ ...filters, ...patch });

  const today = new Date();
  const todayISO = toISODate(today);

  const presets = [
    { label: "Today", from: todayISO, to: todayISO },
    { label: "Last 7 days", from: toISODate(addDays(today, -6)), to: todayISO },
    {
      label: "This month",
      from: toISODate(new Date(today.getFullYear(), today.getMonth(), 1)),
      to: todayISO,
    },
    { label: "Last 30 days", from: toISODate(addDays(today, -29)), to: todayISO },
  ];

  const statusLabel = STATUSES.find(
    (s) => s.key === filters.status
  )?.label;

  const hasChips =
    filters.search || filters.department || filters.status;

  return (
    <div className="rounded-2xl border border-white/10 bg-white/5 p-5">
      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
        {/* search */}
        <div className="relative">
          <Search
            size={16}
            className="absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-500"
          />
          <input aria-label="Search name or employee code"
            type="text"
            value={filters.search}
            onChange={(e) => set({ search: e.target.value })}
            placeholder="Search name or employee code"
            className={`${inputClass} pl-10`}
          />
        </div>

        {/* department */}
        <select
          value={filters.department}
          onChange={(e) => set({ department: e.target.value })}
          className={inputClass}
          aria-label="Department"
        >
          <option value="" className="bg-slate-900">
            All departments
          </option>
          {departments.map((department) => (
            <option
              key={department}
              value={department}
              className="bg-slate-900"
            >
              {department}
            </option>
          ))}
        </select>

        {/* status */}
        <select
          value={filters.status}
          onChange={(e) => set({ status: e.target.value })}
          className={inputClass}
          aria-label="Status"
        >
          <option value="" className="bg-slate-900">
            All statuses
          </option>
          {STATUSES.map((status) => (
            <option
              key={status.key}
              value={status.key}
              className="bg-slate-900"
            >
              {status.label}
            </option>
          ))}
        </select>

        {/* reset */}
        <button
          type="button"
          onClick={onReset}
          className="flex items-center justify-center gap-2 rounded-xl bg-slate-700/40 px-4 py-2.5 text-sm font-medium text-slate-200 transition hover:bg-slate-700/70"
        >
          <RotateCcw size={15} />
          Reset filters
        </button>
      </div>

      {/* date range */}
      <div className="mt-4 flex flex-wrap items-end gap-4">
        <div>
          <label className="mb-1.5 flex items-center gap-1.5 text-xs text-slate-400">
            <Calendar size={12} /> From
          </label>
          <input aria-label="From"
            type="date"
            value={filters.from}
            max={filters.to || todayISO}
            onChange={(e) => set({ from: e.target.value })}
            className={`${inputClass} w-44`}
          />
        </div>

        <div>
          <label className="mb-1.5 flex items-center gap-1.5 text-xs text-slate-400">
            <Calendar size={12} /> To
          </label>
          <input aria-label="To"
            type="date"
            value={filters.to}
            min={filters.from}
            max={todayISO}
            onChange={(e) => set({ to: e.target.value })}
            className={`${inputClass} w-44`}
          />
        </div>

        <div className="flex flex-wrap gap-2 pb-0.5">
          {presets.map((preset) => {
            const active =
              filters.from === preset.from &&
              filters.to === preset.to;

            return (
              <button
                key={preset.label}
                type="button"
                onClick={() =>
                  set({ from: preset.from, to: preset.to })
                }
                className={`rounded-full px-3.5 py-1.5 text-xs font-medium transition ${
                  active
                    ? "bg-sky-500/20 text-sky-300"
                    : "bg-slate-700/40 text-slate-300 hover:bg-slate-700/70"
                }`}
              >
                {preset.label}
              </button>
            );
          })}
        </div>
      </div>

      {error && (
        <p className="mt-3 text-sm text-red-400">{error}</p>
      )}

      {/* active filters */}
      {hasChips && (
        <div className="mt-4 flex flex-wrap items-center gap-2">
          <span className="text-xs text-slate-500">
            Active filters:
          </span>

          {filters.search && (
            <Chip
              text={`Search: ${filters.search}`}
              onRemove={() => set({ search: "" })}
            />
          )}

          {filters.department && (
            <Chip
              text={filters.department}
              onRemove={() => set({ department: "" })}
            />
          )}

          {filters.status && (
            <Chip
              text={statusLabel || filters.status}
              onRemove={() => set({ status: "" })}
            />
          )}
        </div>
      )}
    </div>
  );
}

function Chip({ text, onRemove }) {
  return (
    <span className="inline-flex items-center gap-1.5 rounded-full bg-sky-500/15 px-3 py-1 text-xs font-medium text-sky-300">
      {text}
      <button
        type="button"
        onClick={onRemove}
        aria-label={`Remove filter ${text}`}
        className="text-sky-300/70 hover:text-sky-200"
      >
        <X size={12} />
      </button>
    </span>
  );
}
