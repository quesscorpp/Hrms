"use client";

// S-21  Advanced Formula Builder.
// HR picks variables (Basic, HRA ...), operators (+ - * / ( )) and numbers; the formula is built piece by piece,
// shown as chips, calculated live with the current values and can be checked with the server (N-21).
//   <FormulaBuilder open title="HRA" variables={[{name:"Basic", value:30000}]} initial="Basic * 0.40" onSave={(f)=>...} onClose={...} />
import { useEffect, useMemo, useState } from "react";
import { X, Delete, Eraser, CheckCircle2, AlertCircle, Loader2 } from "lucide-react";
import { evaluateFormula, tokenize } from "@/services/formulaLocal";
import { evaluateFormulaRemote } from "@/services/formulaService";

const OPERATORS = ["+", "-", "*", "/", "(", ")"];
const chip = "rounded-lg px-3 py-1.5 text-sm font-medium";

export default function FormulaBuilder({ open, title, variables, initial = "", onSave, onClose }) {
  const [tokens, setTokens] = useState([]);
  const [number, setNumber] = useState("");
  const [server, setServer] = useState(null); // { ok, value | error }
  const [checking, setChecking] = useState(false);

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      if (open) {
        const t = tokenize(initial);
        setTokens(t.ok ? t.tokens : []);
        setNumber("");
        setServer(null);
      }
    });
  }, [open, initial]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e) => e.key === "Escape" && onClose();
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  const varMap = useMemo(() => Object.fromEntries((variables || []).map((v) => [v.name, v.value])), [variables]);
  const formula = tokens.join(" ");
  const local = useMemo(() => (tokens.length ? evaluateFormula(formula, varMap) : null), [tokens, formula, varMap]);

  if (!open) return null;

  const push = (t) => {
    setServer(null);
    setTokens((list) => [...list, t]);
  };

  const addNumber = () => {
    if (number === "" || !/^\d+(\.\d+)?$/.test(number)) return;
    push(number);
    setNumber("");
  };

  const checkWithServer = async () => {
    setChecking(true);
    setServer(await evaluateFormulaRemote(formula, varMap));
    setChecking(false);
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-3" onClick={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Formula builder"
        className="max-h-[92vh] w-full max-w-xl overflow-y-auto rounded-2xl bg-[#111833] p-5 shadow-xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-4 flex items-center justify-between">
          <h3 className="text-base font-semibold text-slate-100">Formula builder{title ? ` - ${title}` : ""}</h3>
          <button onClick={onClose} aria-label="Close" className="rounded-lg p-1 text-slate-400 hover:bg-white/10">
            <X size={18} />
          </button>
        </div>

        {/* the formula so far */}
        <div className="mb-3 flex min-h-[52px] flex-wrap items-center gap-2 rounded-xl border border-white/10 bg-slate-900/60 p-3">
          {tokens.length === 0 && <span className="text-sm text-slate-500">Click a variable, an operator or add a number...</span>}
          {tokens.map((t, i) => (
            <span
              key={i}
              className={`rounded-md px-2 py-1 text-sm ${
                /^[A-Za-z_]/.test(t) ? "bg-sky-500/20 text-sky-200" : /^\d/.test(t) ? "bg-green-500/20 text-green-200" : "bg-white/10 text-slate-200"
              }`}
            >
              {t}
            </span>
          ))}
        </div>

        <p className="mb-2 text-xs uppercase tracking-wide text-slate-400">Variables</p>
        <div className="mb-4 flex flex-wrap gap-2">
          {(variables || []).length === 0 && <span className="text-sm text-slate-500">No variables yet - fill in the Basic Salary first.</span>}
          {(variables || []).map((v) => (
            <button key={v.name} type="button" onClick={() => push(v.name)} className={`${chip} bg-sky-500/15 text-sky-200 hover:bg-sky-500/25`}>
              {v.name} <span className="ml-1 text-xs opacity-70">= {v.value}</span>
            </button>
          ))}
        </div>

        <p className="mb-2 text-xs uppercase tracking-wide text-slate-400">Operators</p>
        <div className="mb-4 flex flex-wrap gap-2">
          {OPERATORS.map((o) => (
            <button key={o} type="button" onClick={() => push(o)} className={`${chip} w-11 bg-white/10 text-slate-100 hover:bg-white/20`}>
              {o}
            </button>
          ))}
          <button type="button" onClick={() => { setServer(null); setTokens((l) => l.slice(0, -1)); }} aria-label="Remove the last item" className={`${chip} bg-white/5 text-slate-300 hover:bg-white/10`}>
            <Delete size={16} />
          </button>
          <button type="button" onClick={() => { setServer(null); setTokens([]); }} aria-label="Clear" className={`${chip} bg-white/5 text-slate-300 hover:bg-white/10`}>
            <Eraser size={16} />
          </button>
        </div>

        <p className="mb-2 text-xs uppercase tracking-wide text-slate-400">Number</p>
        <div className="mb-5 flex gap-2">
          <input aria-label="Value"
            type="number"
            min="0"
            step="any"
            value={number}
            onChange={(e) => setNumber(e.target.value)}
            onKeyDown={(e) => e.key === "Enter" && (e.preventDefault(), addNumber())}
            placeholder="e.g. 0.40"
            className="w-40 rounded-xl border border-white/10 bg-slate-900/60 px-3 py-2 text-sm text-white outline-none focus:border-sky-500"
          />
          <button type="button" onClick={addNumber} className={`${chip} bg-green-500/20 text-green-200 hover:bg-green-500/30`}>Add number</button>
        </div>

        {/* live result */}
        {local && (
          <p className={`mb-3 flex items-start gap-2 rounded-xl border px-3 py-2 text-sm ${local.ok ? "border-green-500/30 bg-green-500/10 text-green-200" : "border-red-500/30 bg-red-500/10 text-red-300"}`}>
            {local.ok ? <CheckCircle2 size={16} className="mt-0.5 shrink-0" /> : <AlertCircle size={16} className="mt-0.5 shrink-0" />}
            {local.ok ? `Result with the current values: ${local.value}` : local.error}
          </p>
        )}
        {server && (
          <p className={`mb-3 rounded-xl border px-3 py-2 text-sm ${server.ok ? "border-green-500/30 bg-green-500/10 text-green-200" : "border-orange-500/30 bg-orange-500/10 text-orange-200"}`}>
            {server.ok ? `Server result: ${server.value}${local?.ok && Math.abs(server.value - local.value) > 0.01 ? " (different from the screen - ask the backend team)" : " - matches"}` : `Server check: ${server.error}`}
          </p>
        )}

        <div className="flex flex-wrap justify-between gap-3">
          <button
            type="button"
            onClick={checkWithServer}
            disabled={!local?.ok || checking}
            className="flex items-center gap-2 rounded-full bg-white/5 px-4 py-2 text-sm text-slate-200 hover:bg-white/10 disabled:opacity-50"
          >
            {checking && <Loader2 size={14} className="animate-spin" />} Check with server
          </button>
          <div className="flex gap-3">
            <button type="button" onClick={onClose} className="rounded-full bg-white/5 px-5 py-2 text-sm text-slate-300 hover:bg-white/10">Cancel</button>
            <button
              type="button"
              disabled={!local?.ok}
              onClick={() => onSave(formula)}
              className="rounded-full bg-green-500 px-5 py-2 text-sm font-semibold text-white hover:bg-green-400 disabled:opacity-50"
            >
              Use this formula
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
