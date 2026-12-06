// Helpers for the payslip screens (T-22, T-24, T-26).

export const MONTHS_SHORT = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

// "2026-11" -> "Nov 2026"
export const shortMonth = (m) => {
  const x = /^(\d{4})-(\d{2})/.exec(String(m || ""));
  return x ? `${MONTHS_SHORT[Number(x[2]) - 1]} ${x[1]}` : String(m || "");
};

// Indian financial year: April - March.   "2026-11" -> "2026-27",  "2027-02" -> "2026-27"
export const financialYearOf = (month) => {
  const x = /^(\d{4})-(\d{2})/.exec(String(month || ""));
  if (!x) return "";
  const y = Number(x[1]);
  const start = Number(x[2]) >= 4 ? y : y - 1;
  return `${start}-${String((start + 1) % 100).padStart(2, "0")}`;
};

export const currentFinancialYear = () => {
  const d = new Date();
  return financialYearOf(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`);
};

const LINE_MATCH = {
  pf: /\b(pf|provident)/i,
  esi: /\besi\b|state insurance/i,
  tax: /tax|tds/i,
};

// total of the lines whose name matches (pf | esi | tax)
export const sumLines = (lines, kind) =>
  lines.filter((l) => LINE_MATCH[kind].test(l.name)).reduce((t, l) => t + l.amount, 0);
