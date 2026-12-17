"use client";

// T-9.1  Makes a modal keyboard-friendly: focus moves in, Tab stays inside, Escape closes, focus returns on close.
//   const ref = useDialogA11y(onClose);   <div role="dialog" aria-modal="true" ref={ref} tabIndex={-1}>
import { useEffect, useRef } from "react";

const FOCUSABLE = 'a[href],button:not([disabled]),input:not([disabled]),select:not([disabled]),textarea:not([disabled]),[tabindex]:not([tabindex="-1"])';

export default function useDialogA11y(onClose) {
  const ref = useRef(null);
  const closeRef = useRef(onClose);

  // keep the latest onClose without touching the ref while rendering
  useEffect(() => {
    closeRef.current = onClose;
  });

  useEffect(() => {
    const node = ref.current;
    const previous = document.activeElement;
    (node?.querySelector(FOCUSABLE) || node)?.focus?.();
    const onKey = (e) => {
      if (e.key === "Escape") return closeRef.current?.();
      if (e.key !== "Tab" || !node) return;
      const items = [...node.querySelectorAll(FOCUSABLE)];
      if (!items.length) return e.preventDefault();
      const first = items[0], last = items[items.length - 1];
      if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
      else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
    };
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("keydown", onKey);
      previous?.focus?.();
    };
  }, []);

  return ref;
}
