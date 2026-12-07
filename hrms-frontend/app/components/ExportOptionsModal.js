"use client";

// S-27  Export options: choose PDF / Excel / CSV and the columns.
//   <ExportOptionsModal open rows={rows} columns={[{key,label}]} fileName="payroll-2026-11" title="Payroll - November 2026" onClose={...} />
import { useEffect, useState } from "react";
import { FileSpreadsheet, FileText, FileDown, X, Loader2 } from "lucide-react";
import { exportPayroll } from "@/services/exportPayroll";

const FORMATS = [
  { id: "excel", label: "Excel (.xlsx)", icon: FileSpreadsheet },
  { id: "csv", label: "CSV (.csv)", icon: FileDown },
  { id: "pdf", label: "PDF (print)", icon: FileText },
];

export default function ExportOptionsModal({ open, rows, columns, fileName, title, onClose }) {
  const [format, setFormat] = useState("excel");
  const [selected, setSelected] = useState([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      if (open) {
        setSelected(columns.map((c) => c.key));
        setError("");
        setBusy(false);
      }
    });
  }, [open, columns]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e) => e.key === "Escape" && onClose();
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  if (!open) return null;

  const toggle = (key) =>
    setSelected((s) => (s.includes(key) ? s.filter((k) => k !== key) : [...s, key]));

  const run = async () => {
    setBusy(true);
    setError("");
    try {
      await exportPayroll({
        format,
        rows,
        columns: columns.filter((c) => selected.includes(c.key)), // keeps the original order
        fileName,
        title,
      });
      onClose();
    } catch (e) {
      setError(e.message || "Export failed");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-3" onClick={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Export options"
        className="w-full max-w-md rounded-2xl bg-[#111833] p-5 shadow-xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-4 flex items-center justify-between">
          <h3 className="text-base font-semibold text-slate-100">Export options</h3>
          <button onClick={onClose} aria-label="Close" className="rounded-lg p-1 text-slate-400 hover:bg-white/10">
            <X size={18} />
          </button>
        </div>

        <p className="mb-2 text-xs uppercase tracking-wide text-slate-400">Format</p>
        <div className="mb-5 grid grid-cols-3 gap-2">
          {FORMATS.map(({ id, label, icon: Icon }) => (
            <button
              key={id}
              onClick={() => setFormat(id)}
              className={`flex flex-col items-center gap-1 rounded-xl border px-2 py-3 text-xs font-medium ${
                format === id
                  ? "border-green-500 bg-green-500/15 text-green-200"
                  : "border-white/10 bg-white/5 text-slate-300 hover:bg-white/10"
              }`}
            >
              <Icon size={18} />
              {label}
            </button>
          ))}
        </div>

        <div className="mb-2 flex items-center justify-between">
          <p className="text-xs uppercase tracking-wide text-slate-400">Columns ({selected.length}/{columns.length})</p>
          <div className="flex gap-3 text-xs">
            <button onClick={() => setSelected(columns.map((c) => c.key))} className="text-sky-300 hover:underline">All</button>
            <button onClick={() => setSelected([])} className="text-sky-300 hover:underline">None</button>
          </div>
        </div>
        <div className="mb-4 grid max-h-48 grid-cols-2 gap-2 overflow-y-auto">
          {columns.map((c) => (
            <label key={c.key} className="flex items-center gap-2 text-sm text-slate-200">
              <input type="checkbox" checked={selected.includes(c.key)} onChange={() => toggle(c.key)} />
              {c.label}
            </label>
          ))}
        </div>

        <p className="mb-3 text-xs text-slate-500">{rows.length} row(s) will be exported.</p>
        {error && <p className="mb-3 rounded-lg border border-red-500/30 bg-red-500/10 px-3 py-2 text-sm text-red-300">{error}</p>}

        <div className="flex justify-end gap-3">
          <button onClick={onClose} className="rounded-full bg-white/5 px-5 py-2 text-sm text-slate-300 hover:bg-white/10">
            Cancel
          </button>
          <button
            onClick={run}
            disabled={busy || selected.length === 0 || rows.length === 0}
            className="flex items-center gap-2 rounded-full bg-green-500 px-5 py-2 text-sm font-semibold text-white hover:bg-green-400 disabled:opacity-50"
          >
            {busy && <Loader2 size={14} className="animate-spin" />} Export
          </button>
        </div>
      </div>
    </div>
  );
}
