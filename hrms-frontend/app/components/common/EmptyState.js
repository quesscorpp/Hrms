"use client";

import { Inbox } from "lucide-react";

export default function EmptyState({
  title = "No records found",
  description = "There is no data to display yet.",
  icon: Icon = Inbox,
  action,
}) {
  return (
    <div className="flex flex-col items-center justify-center px-5 py-12 text-center">
      <div className="mb-4 flex h-16 w-16 items-center justify-center rounded-full bg-sky-500/10 text-sky-400 ring-8 ring-sky-500/5">
        <Icon size={26} />
      </div>
      <h3 className="text-sm font-semibold text-slate-200">{title}</h3>
      {description && <p className="mt-1 max-w-md text-xs text-slate-500">{description}</p>}
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}
