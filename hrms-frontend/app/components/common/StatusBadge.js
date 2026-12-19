"use client";

const statusStyles = {
  ACTIVE: "bg-green-500/15 text-green-400",
  PRESENT: "bg-green-500/15 text-green-400",
  APPROVED: "bg-green-500/15 text-green-400",
  VERIFIED: "bg-green-500/15 text-green-400",
  COMPLETED: "bg-green-500/15 text-green-400",
  PENDING: "bg-yellow-500/15 text-yellow-400",
  LATE: "bg-orange-500/15 text-orange-400",
  REQUEST_REUPLOAD: "bg-orange-500/15 text-orange-400",
  ABSENT: "bg-red-500/15 text-red-400",
  REJECTED: "bg-red-500/15 text-red-400",
  INACTIVE: "bg-slate-700/50 text-slate-400",
  CANCELLED: "bg-slate-700/50 text-slate-400",
  LEAVE: "bg-sky-500/15 text-sky-400",
  ON_LEAVE: "bg-sky-500/15 text-sky-400",
  HALF_DAY: "bg-yellow-500/15 text-yellow-400",
  EARLY_EXIT: "bg-orange-500/15 text-orange-400",
  OVERTIME: "bg-green-500/15 text-green-300",
  HOLIDAY: "bg-purple-500/15 text-purple-400",
  WEEKLY_OFF: "bg-slate-700/50 text-slate-300",
  NOT_UPLOADED: "bg-slate-700/50 text-slate-400",
  MALWARE_SCANNING: "bg-sky-500/15 text-sky-400",
  SCANNING: "bg-sky-500/15 text-sky-400",
  QUARANTINED: "bg-red-500/15 text-red-400",
  INFECTED: "bg-red-500/15 text-red-400",
  CLEAN: "bg-green-500/15 text-green-400",
  MANAGER_APPROVED: "bg-sky-500/15 text-sky-400",
  FINANCE_APPROVED: "bg-green-500/15 text-green-400",
  PAID: "bg-green-500/15 text-green-400",
  DRAFT: "bg-slate-700/50 text-slate-300",
  PROCESSING: "bg-sky-500/15 text-sky-400",
  LOCKED: "bg-purple-500/15 text-purple-400",
  OPEN: "bg-green-500/15 text-green-400",
  CLOSED: "bg-slate-700/50 text-slate-400",
  ASSIGNED: "bg-yellow-500/15 text-yellow-400",
  AVAILABLE: "bg-green-500/15 text-green-400",
  REUPLOAD_REQUESTED: "bg-orange-500/15 text-orange-400",
};

// the small dot in front of the text: same colour as the text
const dotFor = (cls) => (cls || "").split(" ").find((c) => c.startsWith("text-")) || "text-slate-300";

const statusLabels = {
  REQUEST_REUPLOAD: "Re-upload requested",
  NOT_UPLOADED: "Not uploaded",
  MALWARE_SCANNING: "Scanning",
  SCANNING: "Scanning",
  QUARANTINED: "Quarantined",
  INFECTED: "Infected",
  CLEAN: "Clean",
  MANAGER_APPROVED: "Manager approved",
  FINANCE_APPROVED: "Finance approved",
  REUPLOAD_REQUESTED: "Re-upload requested",
  ON_LEAVE: "On Leave",
  HALF_DAY: "Half Day",
  EARLY_EXIT: "Early Exit",
  WEEKLY_OFF: "Weekly Off",
};

export default function StatusBadge({ status, label, className = "" }) {
  const key = String(status || "UNKNOWN").trim().toUpperCase().replace(/[\s-]+/g, "_");
  const display = label || statusLabels[key] || key.replace(/_/g, " ");

  const style = statusStyles[key] || "bg-slate-700/50 text-slate-300";

  return (
    <span className={`inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-xs font-semibold ${style} ${className}`}>
      <span className={`h-1.5 w-1.5 rounded-full bg-current ${dotFor(style)}`} aria-hidden="true" />
      {display || "—"}
    </span>
  );
}
