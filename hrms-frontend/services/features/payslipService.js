import api from "./api";
import { fetchBlobUrl } from "../api";

// T-18 / T-19  Payslips of the logged-in employee.
// ASSUMED endpoints (not in the backend task list yet): confirm with Naresh/Varma, change only here.

// GET http://localhost:8080/api/v1/payslips?employeeId=8
//   -> [{ id, month: "2026-10", grossSalary, totalDeductions, netSalary, generatedAt }]
export const getPayslips = (employeeId) => api.get("/payslips", { params: { employeeId } });

// GET http://localhost:8080/api/v1/payslips/{id}/pdf   (application/pdf)
// <iframe> / react-pdf cannot send the login token, so the file is fetched with the token
// and the browser gets a temporary blob: URL.
export const getPayslipPdfUrl = (id) => fetchBlobUrl(`/api/v1/payslips/${id}/pdf`);

// T-22  GET /api/v1/payslips/{id}  -> one payslip with its salary lines
//   { id, month, grossSalary, totalDeductions, netSalary,
//     earnings: [{ name: "Basic", amount: 25000 }], deductions: [{ name: "PF", amount: 3000 }] }
export const getPayslipDetail = (id) => api.get(`/payslips/${id}`);

// T-24  GET /api/v1/payslips/ytd?employeeId=8&financialYear=2026-27
//   { financialYear, monthsProcessed, ytdGross, ytdTax, ytdPf, ytdEsi, annualTaxLimit?, annualPfLimit?, annualEsiLimit? }
export const getYtdSummary = (employeeId, financialYear) =>
  api.get("/payslips/ytd", { params: { employeeId, financialYear } });

// T-24  the PF / ESI rules (Naresh N-27, already on main) are used to work out the annual limits
export const getStatutoryRules = () => api.get("/payroll/statutory-config");

const num = (v) => {
  const n = Number(v);
  return Number.isFinite(n) ? n : 0;
};

export const normalizePayslips = (d) => {
  const list = Array.isArray(d) ? d : d?.payslips ?? d?.content ?? [];
  return list
    .map((p, i) => {
      const gross = num(p.grossSalary ?? p.gross);
      const deductions = num(p.totalDeductions ?? p.deductions);
      const net = p.netSalary ?? p.net;
      return {
        id: p.id ?? p.payslipId ?? i,
        month: String(p.month || p.period || "").slice(0, 7),
        gross,
        deductions,
        net: net === undefined || net === null ? gross - deductions : num(net),
        generatedAt: p.generatedAt || p.createdAt || "",
      };
    })
    .sort((a, b) => b.month.localeCompare(a.month)); // newest first
};

// salary lines of one payslip -> { earnings: [{name, amount}], deductions: [{name, amount}] }
// accepts  earnings/deductions arrays  OR one "items" / "components" array with a type
export const normalizeDetail = (d) => {
  const line = (x, k) => ({ name: x.name || x.componentName || x.component || `Line ${k + 1}`, amount: num(x.amount ?? x.value) });
  let earnings = Array.isArray(d?.earnings) ? d.earnings.map(line) : null;
  let deductions = Array.isArray(d?.deductions) ? d.deductions.map(line) : null;
  const items = d?.items ?? d?.components ?? d?.lines;
  if ((!earnings || !deductions) && Array.isArray(items)) {
    const isDed = (x) => /DEDUCT/i.test(String(x.type || x.componentType || ""));
    earnings = earnings ?? items.filter((x) => !isDed(x)).map(line);
    deductions = deductions ?? items.filter(isDed).map(line);
  }
  return { earnings: earnings ?? [], deductions: deductions ?? [], hasLines: Boolean(earnings?.length || deductions?.length) };
};

export const normalizeRules = (d) => ({
  pfPercent: num(d?.pfPercent ?? d?.pfRate ?? 12),
  esiPercent: num(d?.esiPercent ?? d?.esiRate ?? 1.75),
  esiGrossThreshold: num(d?.esiGrossThreshold ?? d?.esiThreshold ?? 21000),
});
