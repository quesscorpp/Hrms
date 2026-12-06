import { request } from "./api";
import { ENDPOINTS } from "./endpoints";

// ======================================================
// PAYROLL ROLE CONFIGURATION
// ======================================================

export const PAYROLL_ROLES = [
  "SUPER_ADMIN",
  "HR_ADMIN",
  "HR_EXECUTIVE",
  "FINANCE_ADMIN",
];

// Normalize role values received from login/localStorage.
export const normalizeRole = (role) => {
  return String(role || "")
    .trim()
    .toUpperCase()
    .replace(/[\s-]+/g, "_");
};

// Get currently logged-in user.
export const getCurrentUser = () => {
  if (typeof window === "undefined") return {};

  try {
    return JSON.parse(localStorage.getItem("user") || "{}");
  } catch {
    return {};
  }
};

// Get current user's role.
export const getCurrentUserRole = () => {
  const user = getCurrentUser();

  return normalizeRole(user.role || user.authority);
};

// Check whether user can access payroll screens.
export const canAccessPayroll = (role = getCurrentUserRole()) => {
  return PAYROLL_ROLES.includes(normalizeRole(role));
};

// Finance Admin and Super Admin can view Net Pay.
export const canViewNetPay = (role = getCurrentUserRole()) => {
  const normalizedRole = normalizeRole(role);

  return [
    "FINANCE_ADMIN",
    "SUPER_ADMIN",
  ].includes(normalizedRole);
};

// HR Executive and other permitted HR roles can view Gross Pay.
export const canViewGrossPay = (role = getCurrentUserRole()) => {
  return canAccessPayroll(role);
};

// Only authorized roles can view deductions.
export const canViewDeductions = (role = getCurrentUserRole()) => {
  return canViewNetPay(role);
};

// Mask sensitive salary information.
export const maskSalary = "••••••••";

// ======================================================
// COMMON HELPERS
// ======================================================

export const formatMoney = (value) =>
  `₹${Number(value || 0).toLocaleString("en-IN", {
    maximumFractionDigits: 2,
  })}`;

// "2026-10" -> "October 2026"
export const monthLabel = (month) => {
  if (!/^\d{4}-\d{2}$/.test(month || "")) return "";

  const [y, m] = month.split("-").map(Number);

  return new Date(y, m - 1, 1).toLocaleDateString(
    "en-IN",
    {
      month: "long",
      year: "numeric",
    }
  );
};

export const currentMonth = () => {
  const t = new Date();

  return `${t.getFullYear()}-${String(
    t.getMonth() + 1
  ).padStart(2, "0")}`;
};

// ======================================================
// S-12 SALARY STRUCTURE
// ======================================================

// POST /api/v1/payroll/components
export const createComponent = ({
  name,
  type,
  calculationType,
  defaultValue,
}) =>
  request(ENDPOINTS.payrollComponents, {
    method: "POST",
    body: JSON.stringify({
      name,
      type,
      calculationType,
      defaultValue,
    }),
  });

// POST /api/v1/payroll/structure
export const createSalaryStructure = ({
  designation,
  totalEarnings,
  components,
}) =>
  request(ENDPOINTS.payrollStructure, {
    method: "POST",
    body: JSON.stringify({
      designation,
      totalEarnings,
      components,
    }),
  });

// ======================================================
// S-15 PAYROLL PROCESSING
// ======================================================

const num = (value) =>
  value === null ||
  value === undefined ||
  value === ""
    ? 0
    : Number(value);

// Normalize payroll record.
export const normalizeRecord = (r) => ({
  id: r.id ?? r.employeeId,

  employeeId:
    r.employeeId ?? r.employee?.id,

  employeeName:
    r.employeeName ||
    r.employee?.fullName ||
    r.employee?.name ||
    `Employee ${r.employeeId ?? ""}`.trim(),

  gross: num(
    r.grossSalary ??
    r.gross ??
    r.grossPay ??
    r.totalEarnings
  ),

  deductions: num(
    r.totalDeductions ??
    r.deductions
  ),

  net: num(
    r.netSalary ??
    r.netPay ??
    r.net
  ),

  status: String(r.status || "").toUpperCase(),
});

// Apply role-based masking before displaying payroll records.
// This is a UI helper, not a substitute for backend authorization.
export const getRoleBasedPayrollRecord = (
  record,
  role = getCurrentUserRole()
) => {
  const normalizedRole = normalizeRole(role);

  return {
    ...record,

    gross: canViewGrossPay(normalizedRole)
      ? record.gross
      : maskSalary,

    deductions: canViewDeductions(normalizedRole)
      ? record.deductions
      : maskSalary,

    net: canViewNetPay(normalizedRole)
      ? record.net
      : maskSalary,
  };
};

// POST /api/v1/payroll/process/{month}
export const processPayroll = async (month) => {
  const data = await request(
    ENDPOINTS.payrollProcess(month),
    {
      method: "POST",
    }
  );

  const records = Array.isArray(data?.records)
    ? data.records.map(normalizeRecord)
    : [];

  return {
    message: data?.message || "",

    totalProcessed:
      data?.totalEmployeesProcessed ?? records.length,

    records,
  };
};
