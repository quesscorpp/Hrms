// Roles are ASSUMED: confirm the exact names with Naresh.
export const ADJUST_ROLES = ["SUPER_ADMIN", "FINANCE_ADMIN"];
export const DRAFT_VIEW_ROLES = [
  ...ADJUST_ROLES,
  "FINANCE",
  "PAYROLL",
  "HR_ADMIN",
  "HR",
];

const num = (v) => {
  const n = Number(v);
  return Number.isFinite(n) ? n : 0;
};
const isSet = (v) => v !== null && v !== undefined && v !== "";

// "2026-10" for the current month
export const currentMonth = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
};

// "2026-11" -> "November 2026"
export const formatPeriod = (value) => {
  if (!value) return "";
  const m = /^(\d{4})-(\d{2})/.exec(String(value));
  if (!m) return String(value);
  return new Date(Number(m[1]), Number(m[2]) - 1, 1).toLocaleDateString(undefined, {
    month: "long",
    year: "numeric",
  });
};

// ---- Field mapping: change here if Naresh's response names differ ----
const fullName = (r) =>
  r.employeeName ||
  r.fullName ||
  [r.firstName, r.lastName].filter(Boolean).join(" ") ||
  [r.employee?.firstName, r.employee?.lastName].filter(Boolean).join(" ") ||
  r.employee?.name ||
  "";

export const normalizeRecord = (r, i) => {
  const gross = num(r.grossSalary ?? r.gross ?? r.grossPay);
  const deductions = num(r.totalDeductions ?? r.deductions);
  const netRaw = r.netSalary ?? r.netPay ?? r.net;
  const employeeId = r.employeeId ?? r.employee?.id ?? null;
  const items = r.items ?? r.components ?? [];

  return {
    id: r.id ?? r.payrollId ?? i, // payroll record id, used by /payroll/{id}/adjust
    employeeId,
    code: r.employeeCode || r.employee?.employeeCode || "",
    name: fullName(r) || `Employee ${employeeId ?? i}`,
    department: r.department?.name || r.department || r.employee?.department?.name || "—",
    gross,
    deductions,
    lop: num(r.lopDeduction ?? r.lop),
    net: isSet(netRaw) ? num(netRaw) : gross - deductions,
    adjusted: Boolean(r.adjusted ?? r.manuallyAdjusted),
    // T-23: saved Approve / Reject mark of this employee (only when the server sends it)
    reviewStatus: ["APPROVED", "REJECTED"].includes(String(r.reviewStatus || "").toUpperCase())
      ? String(r.reviewStatus).toUpperCase()
      : "",
    reviewReason: r.reviewReason || "",
    items: items.map((it, k) => {
      const type = String(it.type || it.componentType || "").toUpperCase();
      return {
        key: it.id ?? it.componentId ?? k,
        name: it.name || it.componentName || it.component || "Component",
        type: type === "DEDUCTION" ? "DEDUCTION" : "EARNING",
        amount: num(it.amount ?? it.value ?? it.calculatedAmount),
      };
    }),
  };
};

export const normalizeDraft = (d, month) => {
  const data = d || {};
  const list = Array.isArray(data)
    ? data
    : data.rows ?? data.entries ?? data.employees ?? data.payrolls ?? data.content ?? [];
  return {
    period: data.month || data.period || month,
    status: String(data.status || "DRAFT").toUpperCase(),
    processedAt: data.processedAt || "",
    currency: data.currency || "INR",
    rows: list.map(normalizeRecord),
  };
};

export const isLocked = (status) => status === "LOCKED";

// The audit rows may come in two shapes, both are handled:
//  A) one row per adjustment: { action, oldGross, newGross, oldDeductions, ... }
//  B) one row per changed field: { fieldName: "grossSalary", previousValue, newValue, ... }
//     Rows saved by the same change (same time, user and reason) are shown as ONE line.
const toNum = (v) => (v === null || v === undefined || v === "" || Number.isNaN(Number(v)) ? undefined : Number(v));

export const normalizeEntryAudit = (d) => {
  const list = Array.isArray(d) ? d : d?.content ?? d?.entries ?? [];

  if (list.some((a) => a.fieldName)) {
    const groups = new Map();
    list.forEach((a, i) => {
      const id = `${a.changedAt || a.createdAt || i}|${a.changedBy || a.user || ""}|${a.reason || ""}`;
      if (!groups.has(id)) {
        groups.set(id, {
          key: a.id ?? i,
          action: "ADJUSTED",
          reason: a.reason || "",
          changedBy: a.changedBy || a.user || "—",
          changedAt: a.changedAt || a.createdAt || "",
        });
      }
      const g = groups.get(id);
      const oldV = toNum(a.previousValue ?? a.oldValue);
      const newV = toNum(a.newValue);
      const field = String(a.fieldName);
      if (field === "grossSalary") Object.assign(g, { oldGross: oldV, newGross: newV });
      else if (field === "totalDeductions") Object.assign(g, { oldDeductions: oldV, newDeductions: newV });
      else if (field === "netSalary") Object.assign(g, { oldNet: oldV, newNet: newV });
    });
    return [...groups.values()];
  }

  return list.map((a, i) => ({
    key: a.id ?? i,
    action: String(a.action || "ADJUSTED").toUpperCase(),
    oldGross: a.oldGross,
    newGross: a.newGross,
    oldDeductions: a.oldDeductions,
    newDeductions: a.newDeductions,
    oldNet: a.oldNet ?? a.oldNetPay,
    newNet: a.newNet ?? a.newNetPay,
    reason: a.reason || "",
    changedBy: a.changedBy || a.user || "—",
    changedAt: a.changedAt || a.createdAt || "",
  }));
};
