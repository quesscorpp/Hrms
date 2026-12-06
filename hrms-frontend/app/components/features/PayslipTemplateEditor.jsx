"use client";

// T-21  Interactive Payslip Template Editor.
// Admins drag the fields (Logo, Name, Bank Details ...) on an A4 sheet; tick / untick a field to show or hide it.
// Keyboard: click a field, then arrow keys move it (Shift = bigger steps).
// Save:  PUT /api/v1/payslip-templates/default   { fields: [{ key, x, y, visible }] }   (x, y = % of the sheet)
// The backend template API is not built yet, so until it exists the layout is kept in THIS browser (localStorage)
// and the screen says so. Load: GET the same URL, then the browser copy, then the default layout.
import { useCallback, useEffect, useRef, useState } from "react";
import Alert from "./Alert.jsx";
import api from "../../../services/features/api.js";
import { callApi } from "../../../services/features/utils/callApi.js";

const STORE_KEY = "payslip-template";

// w = width of the box in % of the sheet, h = height in %
const FIELD_DEFS = [
  { key: "logo", label: "Company logo", w: 22, h: 9, sample: "LOGO" },
  { key: "companyName", label: "Company name", w: 46, h: 6, sample: "Your Company Pvt Ltd" },
  { key: "payslipTitle", label: "Payslip title / month", w: 40, h: 5, sample: "Payslip - November 2026" },
  { key: "employeeName", label: "Employee name", w: 44, h: 5, sample: "Name: Ravi Kumar" },
  { key: "employeeId", label: "Employee ID", w: 36, h: 5, sample: "Employee ID: EMP-008" },
  { key: "designation", label: "Designation", w: 40, h: 5, sample: "Designation: Software Engineer" },
  { key: "bankDetails", label: "Bank details", w: 46, h: 9, sample: "Bank: HDFC Bank\nA/c: XXXX 4321" },
  { key: "earnings", label: "Earnings table", w: 44, h: 20, sample: "Earnings\nBasic ....... 25,000\nHRA ........ 10,000" },
  { key: "deductions", label: "Deductions table", w: 44, h: 20, sample: "Deductions\nPF ......... 3,000\nProf. Tax ..... 200" },
  { key: "netPay", label: "Net pay", w: 40, h: 7, sample: "Net Pay: 42,800" },
  { key: "signature", label: "Signature", w: 30, h: 8, sample: "Authorised signatory" },
];

const DEFAULT_POS = {
  logo: [6, 4], companyName: [32, 5], payslipTitle: [32, 12], employeeName: [6, 22], employeeId: [54, 22],
  designation: [6, 28], bankDetails: [54, 28], earnings: [6, 40], deductions: [52, 40], netPay: [6, 66], signature: [62, 84],
};

const defaultLayout = () =>
  FIELD_DEFS.map((f) => ({ key: f.key, x: DEFAULT_POS[f.key][0], y: DEFAULT_POS[f.key][1], visible: true }));

// merge a saved layout with the known fields (a new field appears with its default place)
const mergeLayout = (saved) => {
  const byKey = Object.fromEntries((Array.isArray(saved) ? saved : []).map((f) => [f.key, f]));
  return defaultLayout().map((d) => {
    const s = byKey[d.key];
    return s ? { key: d.key, x: Number(s.x) || 0, y: Number(s.y) || 0, visible: s.visible !== false } : d;
  });
};

const clamp = (v, min, max) => Math.min(max, Math.max(min, v));

export default function PayslipTemplateEditor() {
  const [layout, setLayout] = useState(defaultLayout);
  const [selected, setSelected] = useState(null);
  const [message, setMessage] = useState({ type: "", text: "" });
  const [saving, setSaving] = useState(false);
  const [dirty, setDirty] = useState(false);
  const sheetRef = useRef(null);
  const dragRef = useRef(null);

  // load
  useEffect(() => {
    (async () => {
      const r = await callApi(() => api.get("/payslip-templates/default"));
      if (r.ok && Array.isArray(r.data?.fields)) {
        setLayout(mergeLayout(r.data.fields));
        return;
      }
      try {
        const raw = localStorage.getItem(STORE_KEY);
        if (raw) setLayout(mergeLayout(JSON.parse(raw)));
      } catch {
        /* no saved copy */
      }
    })();
  }, []);

  const move = useCallback((key, x, y) => {
    const def = FIELD_DEFS.find((f) => f.key === key);
    setDirty(true);
    setLayout((list) =>
      list.map((f) => (f.key === key ? { ...f, x: clamp(x, 0, 100 - def.w), y: clamp(y, 0, 100 - def.h) } : f))
    );
  }, []);

  // ---- drag with the mouse / finger (pointer events) ----
  const onPointerDown = (e, f) => {
    e.preventDefault();
    const rect = sheetRef.current.getBoundingClientRect();
    dragRef.current = { key: f.key, dx: e.clientX - (rect.left + (f.x / 100) * rect.width), dy: e.clientY - (rect.top + (f.y / 100) * rect.height) };
    setSelected(f.key);
    e.currentTarget.setPointerCapture(e.pointerId);
  };
  const onPointerMove = (e) => {
    const d = dragRef.current;
    if (!d) return;
    const rect = sheetRef.current.getBoundingClientRect();
    move(d.key, ((e.clientX - d.dx - rect.left) / rect.width) * 100, ((e.clientY - d.dy - rect.top) / rect.height) * 100);
  };
  const onPointerUp = () => {
    dragRef.current = null;
  };

  // ---- keyboard ----
  const onKeyDown = (e, f) => {
    const step = e.shiftKey ? 5 : 1;
    const moves = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] };
    if (moves[e.key]) {
      e.preventDefault();
      move(f.key, f.x + moves[e.key][0], f.y + moves[e.key][1]);
    }
  };

  const toggle = (key) => {
    setDirty(true);
    setLayout((list) => list.map((f) => (f.key === key ? { ...f, visible: !f.visible } : f)));
  };

  const reset = () => {
    setLayout(defaultLayout());
    setDirty(true);
    setMessage({ type: "", text: "" });
  };

  const save = async () => {
    setSaving(true);
    setMessage({ type: "", text: "" });
    const fields = layout.map((f) => ({ key: f.key, x: Math.round(f.x * 10) / 10, y: Math.round(f.y * 10) / 10, visible: f.visible }));
    const r = await callApi(() => api.put("/payslip-templates/default", { fields }));
    if (r.ok) {
      setMessage({ type: "success", text: "Template saved. New payslips use this layout." });
    } else {
      try {
        localStorage.setItem(STORE_KEY, JSON.stringify(fields));
        setMessage({
          type: "warning",
          text:
            r.status === 404 || r.status === 405 || /no static resource|not found|not supported/i.test(String(r.data?.message || ""))
              ? "The backend template API (PUT /api/v1/payslip-templates/default) is not ready, so the layout was saved in this browser only. The PDF payslips do not use it yet."
              : `The server did not accept the template (${r.data?.message || r.status}). The layout was saved in this browser only.`,
        });
      } catch {
        setMessage({ type: "error", text: "Could not save the template." });
      }
    }
    setDirty(false);
    setSaving(false);
  };

  return (
    <div>
      <Alert type={message.type || "info"} message={message.text} />

      <div className="grid gap-5 lg:grid-cols-[1fr_260px]">
        {/* the sheet */}
        <div className="mx-auto w-full max-w-[560px]">
          <div
            ref={sheetRef}
            className="relative w-full select-none overflow-hidden rounded-lg border border-white/20 bg-white text-slate-800 shadow-lg"
            style={{ aspectRatio: "210 / 297", touchAction: "none" }}
            onClick={() => setSelected(null)}
          >
            {layout
              .filter((f) => f.visible)
              .map((f) => {
                const def = FIELD_DEFS.find((d) => d.key === f.key);
                const active = selected === f.key;
                return (
                  <div
                    key={f.key}
                    tabIndex={0}
                    role="button"
                    aria-label={`${def.label}. Drag, or use the arrow keys, to move.`}
                    onClick={(e) => e.stopPropagation()}
                    onPointerDown={(e) => onPointerDown(e, f)}
                    onPointerMove={onPointerMove}
                    onPointerUp={onPointerUp}
                    onKeyDown={(e) => onKeyDown(e, f)}
                    onFocus={() => setSelected(f.key)}
                    className={`absolute cursor-grab overflow-hidden whitespace-pre-line rounded border px-1.5 py-1 text-[9px] leading-tight active:cursor-grabbing sm:text-[11px] ${
                      active ? "border-sky-500 bg-sky-100 ring-2 ring-sky-400" : "border-dashed border-slate-400 bg-slate-50"
                    }`}
                    style={{ left: `${f.x}%`, top: `${f.y}%`, width: `${def.w}%`, height: `${def.h}%` }}
                  >
                    {f.key === "logo" ? <span className="font-bold text-slate-500">{def.sample}</span> : def.sample}
                  </div>
                );
              })}
          </div>
          <p className="mt-2 text-center text-xs text-slate-400">Drag a field to move it. Click a field and use the arrow keys for small steps.</p>
        </div>

        {/* the field list */}
        <div className="rounded-xl border border-white/10 bg-white/5 p-4">
          <h3 className="mb-3 text-sm font-semibold text-slate-100">Fields on the payslip</h3>
          <ul className="mb-4 space-y-2">
            {layout.map((f) => {
              const def = FIELD_DEFS.find((d) => d.key === f.key);
              return (
                <li key={f.key}>
                  <label className="flex items-center gap-2 text-sm text-slate-200">
                    <input type="checkbox" checked={f.visible} onChange={() => toggle(f.key)} />
                    <button type="button" onClick={() => f.visible && setSelected(f.key)} className={`text-left ${selected === f.key ? "font-semibold text-sky-300" : ""}`}>
                      {def.label}
                    </button>
                  </label>
                </li>
              );
            })}
          </ul>
          <div className="flex flex-wrap gap-2">
            <button onClick={save} disabled={saving || !dirty} className="rounded-lg bg-green-600 px-4 py-2 text-sm font-medium text-white hover:bg-green-700 disabled:opacity-50">
              {saving ? "Saving..." : "Save template"}
            </button>
            <button onClick={reset} disabled={saving} className="rounded-lg bg-slate-800 px-4 py-2 text-sm text-slate-300 hover:bg-white/10 disabled:opacity-50">
              Reset layout
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
