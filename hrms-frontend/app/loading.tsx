export default function Loading() {
  return (
    <div role="status" aria-live="polite" className="flex min-h-screen items-center justify-center bg-[#0b1020] text-slate-300">
      <span className="animate-pulse text-sm">Loading...</span>
    </div>
  );
}
