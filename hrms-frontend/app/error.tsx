"use client";

import { ErrorFallback } from "./components/common/ErrorBoundary";

// Next.js route-level error page (T-9.1)
export default function Error({ error, reset }: { error: Error; reset: () => void }) {
  return (
    <div className="min-h-screen bg-[#0b1020] p-4 text-slate-200">
      <ErrorFallback error={error} onRetry={reset} />
    </div>
  );
}
