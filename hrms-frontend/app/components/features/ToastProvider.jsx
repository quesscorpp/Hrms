"use client";

// T-28  Toast notification system.
//   const toast = useToast();
//   toast.success("Saved");   toast.error("Something failed");   toast.info("...");   toast.warning("...");
//   toast.bulk({ label: "Employees", total: 50, success: 45, failed: 5, failures: ["Ravi - no bank account", ...] })
//        -> "45/50 Employees Processed Successfully, 5 Failed"  (+ the first failure reasons)
// Only ONE toast is shown at a time: a new toast replaces the current one (no stacking on repeated failures).
// ToastProvider is placed once in MainLayout, so every page can use it.
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";

const ToastContext = createContext(null);
const AUTO_CLOSE_MS = { success: 4000, info: 4000, warning: 7000, error: 8000 };

const STYLE = {
  success: "border-green-500/40 bg-green-500/15 text-green-100",
  error: "border-red-500/40 bg-red-500/15 text-red-100",
  warning: "border-orange-500/40 bg-orange-500/15 text-orange-100",
  info: "border-sky-500/40 bg-sky-500/15 text-sky-100",
};
const ICON = { success: "✓", error: "✕", warning: "!", info: "i" };

export function ToastProvider({ children }) {
  const [toasts, setToasts] = useState([]);
  const nextId = useRef(1);

  const remove = useCallback((id) => setToasts((list) => list.filter((t) => t.id !== id)), []);

  const push = useCallback((type, message, details = []) => {
    const id = nextId.current++;
    // one toast at a time: a new one REPLACES the old one; the same message again keeps the current toast
    setToasts((list) => (list[0] && list[0].type === type && list[0].message === message ? list : [{ id, type, message, details }]));
    return id;
  }, []);

  const api = useMemo(
    () => ({
      success: (m) => push("success", m),
      error: (m) => push("error", m),
      warning: (m) => push("warning", m),
      info: (m) => push("info", m),
      // result of a bulk action
      bulk: ({ label = "Items", total, success, failed, failures = [] }) => {
        const t = total ?? success + failed;
        const type = failed === 0 ? "success" : success === 0 ? "error" : "warning";
        const message =
          failed === 0
            ? `${success}/${t} ${label} Processed Successfully`
            : `${success}/${t} ${label} Processed Successfully, ${failed} Failed`;
        return push(type, message, failures.slice(0, 5).concat(failures.length > 5 ? [`...and ${failures.length - 5} more`] : []));
      },
      dismiss: remove,
    }),
    [push, remove]
  );

  return (
    <ToastContext.Provider value={api}>
      {children}
      <div
        className="pointer-events-none fixed right-4 top-4 z-[100] flex w-[min(92vw,380px)] flex-col gap-3"
        aria-live="polite"
      >
        {toasts.map((t) => (
          <ToastItem key={t.id} toast={t} onClose={() => remove(t.id)} />
        ))}
      </div>
    </ToastContext.Provider>
  );
}

function ToastItem({ toast, onClose }) {
  // FIX: keep the latest onClose in a ref, so the timer is NOT restarted
  // every time another toast is added and the list re-renders.
  const closeRef = useRef(onClose);
  useEffect(() => {
    closeRef.current = onClose;
  });

  useEffect(() => {
    const timer = setTimeout(() => closeRef.current(), AUTO_CLOSE_MS[toast.type] || 5000);
    return () => clearTimeout(timer);
  }, [toast.id, toast.type]);

  return (
    <div
      role={toast.type === "error" ? "alert" : "status"}
      className={`pointer-events-auto flex items-start gap-3 rounded-xl border px-4 py-3 text-sm shadow-lg backdrop-blur ${STYLE[toast.type]}`}
    >
      <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-black/25 text-xs font-bold">
        {ICON[toast.type]}
      </span>
      <div className="min-w-0 flex-1">
        <p className="font-medium">{toast.message}</p>
        {toast.details.length > 0 && (
          <ul className="mt-1 list-disc space-y-0.5 pl-4 text-xs opacity-90">
            {toast.details.map((d, i) => (
              <li key={i}>{d}</li>
            ))}
          </ul>
        )}
      </div>
      <button onClick={onClose} aria-label="Close" className="shrink-0 text-lg leading-none opacity-70 hover:opacity-100">
        ×
      </button>
    </div>
  );
}

// If a page is shown without the provider, the calls do nothing instead of crashing.
const NOOP = { success() {}, error() {}, warning() {}, info() {}, bulk() {}, dismiss() {} };
export const useToast = () => useContext(ToastContext) || NOOP;