// Grey pulsing placeholders shown while data is loading.

export function Skeleton({ className = "" }) {
  return <div className={`animate-pulse rounded-lg bg-white/10 ${className}`} />;
}

// 4 columns with 2 fake cards each (Recruitment board)
export function KanbanSkeleton() {
  return (
    <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
      {[0, 1, 2, 3].map((col) => (
        <div
          key={col}
          className="rounded-2xl border border-white/10 bg-white/5 p-3"
        >
          <Skeleton className="mb-4 h-5 w-28" />
          {[0, 1].map((i) => (
            <div
              key={i}
              className="mb-3 rounded-xl border border-white/10 p-4"
            >
              <div className="flex items-center gap-3">
                <Skeleton className="h-10 w-10 rounded-full" />
                <div className="flex-1 space-y-2">
                  <Skeleton className="h-3 w-3/4" />
                  <Skeleton className="h-3 w-1/2" />
                </div>
              </div>
              <Skeleton className="mt-4 h-3 w-full" />
            </div>
          ))}
        </div>
      ))}
    </div>
  );
}

// list on the left + big preview on the right (Documents page)
export function DocumentsSkeleton() {
  return (
    <div className="grid gap-6 xl:grid-cols-[320px_1fr]">
      <div className="rounded-2xl border border-white/10 bg-white/5 p-4">
        <Skeleton className="mb-4 h-10 w-full" />
        {[0, 1, 2, 3, 4].map((i) => (
          <div key={i} className="mb-3 space-y-2 border-t border-white/10 pt-3">
            <Skeleton className="h-3 w-2/3" />
            <Skeleton className="h-3 w-1/3" />
          </div>
        ))}
      </div>
      <div className="rounded-2xl border border-white/10 bg-white/5 p-4">
        <Skeleton className="mb-4 h-6 w-48" />
        <Skeleton className="h-[420px] w-full" />
      </div>
    </div>
  );
}

// table rows (Dashboard)
export function TableRowsSkeleton({ rows = 3, cols = 3 }) {
  return Array.from({ length: rows }).map((_, r) => (
    <tr key={r} className="border-t border-white/10">
      <td colSpan={cols} className="px-5 py-4">
        <Skeleton className="h-8 w-full" />
      </td>
    </tr>
  ));
}

// ---------- T-8.1 / T-4.1 / T-5.x extra skeletons (all announce "loading" to screen readers) ----------
export function SkeletonRegion({ label = "Loading", children }) {
  return (
    <div role="status" aria-busy="true" aria-live="polite">
      <span className="sr-only">{label}...</span>
      {children}
    </div>
  );
}

// list of rows/cards (payslips, claims, offboarding)
export function ListSkeleton({ rows = 4, label = "Loading" }) {
  return (
    <SkeletonRegion label={label}>
      <div className="space-y-3">
        {Array.from({ length: rows }).map((_, i) => (
          <div key={i} className="rounded-xl border border-white/10 bg-white/5 p-4">
            <div className="flex items-center justify-between gap-3">
              <Skeleton className="h-4 w-1/3" />
              <Skeleton className="h-5 w-20" />
            </div>
            <Skeleton className="mt-3 h-3 w-2/3" />
          </div>
        ))}
      </div>
    </SkeletonRegion>
  );
}

// grid of cards (My Assets, tax meters)
export function CardGridSkeleton({ cards = 3, label = "Loading" }) {
  return (
    <SkeletonRegion label={label}>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {Array.from({ length: cards }).map((_, i) => (
          <div key={i} className="rounded-xl border border-white/10 bg-white/5 p-4">
            <Skeleton className="h-4 w-1/2" />
            <Skeleton className="mt-3 h-2.5 w-full" />
            <Skeleton className="mt-3 h-3 w-3/4" />
          </div>
        ))}
      </div>
    </SkeletonRegion>
  );
}

// report: chart block + table rows
export function ReportSkeleton() {
  return (
    <SkeletonRegion label="Loading report">
      <div className="mb-4 rounded-2xl border border-white/10 p-4">
        <Skeleton className="mb-3 h-4 w-40" />
        <Skeleton className="h-52 w-full" />
      </div>
      <div className="rounded-2xl border border-white/10 p-4">
        {Array.from({ length: 6 }).map((_, i) => (
          <Skeleton key={i} className="mb-2 h-8 w-full" />
        ))}
      </div>
    </SkeletonRegion>
  );
}

export function CalendarSkeleton() {
  return (
    <SkeletonRegion label="Loading calendar">
      <div className="grid grid-cols-7 gap-1">
        {Array.from({ length: 35 }).map((_, i) => (
          <Skeleton key={i} className="h-16 w-full sm:h-24" />
        ))}
      </div>
    </SkeletonRegion>
  );
}
