import { Skeleton } from "./components/Skeleton";

// Shown while a page opens: a quiet page-shaped placeholder instead of the word "Loading..."
export default function Loading() {
  return (
    <div role="status" aria-live="polite" className="min-h-screen bg-[#0b1020] p-6 text-slate-300 md:p-10">
      <span className="sr-only">Loading...</span>
      <div className="mx-auto max-w-5xl space-y-6">
        <Skeleton className="h-8 w-56" />
        <Skeleton className="h-4 w-80" />
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          {[0, 1, 2, 3].map((i) => (
            <Skeleton key={i} className="h-24 rounded-2xl" />
          ))}
        </div>
        <Skeleton className="h-64 w-full rounded-2xl" />
      </div>
    </div>
  );
}
