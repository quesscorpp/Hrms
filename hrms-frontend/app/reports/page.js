"use client";

// S-8.1  Advanced reporting (HR Admin / Finance Admin / Super Admin)
//  - dropdowns: Report type, Department; date range From / To
//  - custom columns: tick the columns you want (table + exports use only those)
//  - chart: counts per value of any column (small SVG bar chart, no extra package needed)
//  - virtual scrolling: only the ~20 visible rows exist in the page, so 50,000 rows do not lag
//  - Export Excel (.xlsx) and Export PDF (print dialog -> "Save as PDF")
import { useEffect, useMemo, useRef, useState } from "react";
import * as XLSX from "xlsx";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import { getDepartments, getReportPage } from "@/services/workflowService";
import { useSession } from "@/services/features/utils/useSession";

const ROLES = ["HR_ADMIN", "FINANCE_ADMIN", "SUPER_ADMIN"];
const ROW_H = 40;
const VIEW_H = 440;
const MAX_PAGES = 40; // safety stop: 40 x 500 = 20,000 rows

const cell = (v) => (v === null || v === undefined ? "" : typeof v === "object" ? JSON.stringify(v) : String(v));

function BarChart({ rows, column }) {
  const data = useMemo(() => {
    const counts = {};
    rows.forEach((r) => {
      const k = cell(r[column]) || "(empty)";
      counts[k] = (counts[k] || 0) + 1;
    });
    return Object.entries(counts).sort((a, b) => b[1] - a[1]).slice(0, 10);
  }, [rows, column]);
  if (!data.length) return null;
  const max = Math.max(...data.map((d) => d[1]));
  return (
    <svg role="img" aria-label={`Count of records by ${column}`} viewBox={`0 0 600 ${data.length * 28 + 8}`} className="w-full">
      {data.map(([label, n], i) => (
        <g key={label} transform={`translate(0 ${i * 28 + 4})`}>
          <text x="0" y="16" fontSize="12" fill="#94a3b8">{label.length > 22 ? `${label.slice(0, 21)}…` : label}</text>
          <rect x="170" y="2" width={Math.max(2, (n / max) * 380)} height="18" rx="4" fill="#38bdf8" />
          <text x={176 + (n / max) * 380} y="16" fontSize="12" fill="#e2e8f0">{n}</text>
        </g>
      ))}
    </svg>
  );
}

export default function ReportsPage() {
  const { role, ready } = useSession();
  const [type, setType] = useState("EMPLOYEES");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [dept, setDept] = useState("");
  const [departments, setDepartments] = useState([]);
  const [rows, setRows] = useState([]);
  const [shown, setShown] = useState([]); // chosen columns
  const [chartCol, setChartCol] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [scrollTop, setScrollTop] = useState(0);
  const box = useRef(null);

  useEffect(() => {
    getDepartments().then(setDepartments).catch(() => {});
  }, []);

  const columns = useMemo(() => (rows[0] ? Object.keys(rows[0]).filter((k) => typeof rows[0][k] !== "object") : []), [rows]);
  const cols = columns.filter((c) => shown.includes(c));

  const run = async () => {
    if (from && to && from > to) return setError("'From' date must be before 'To' date.");
    setLoading(true);
    setError("");
    try {
      let all = [];
      let page = 0;
      let totalPages = 1;
      do {
        const res = await getReportPage({ reportType: type, fromDate: from, toDate: to, departmentId: dept, page, size: 500 });
        all = all.concat(res.rows);
        totalPages = res.totalPages;
        page += 1;
      } while (page < totalPages && page < MAX_PAGES);
      setRows(all);
      const keys = all[0] ? Object.keys(all[0]).filter((k) => typeof all[0][k] !== "object") : [];
      setShown(keys);
      setChartCol(keys.find((k) => /department|status|type|category/i.test(k)) || keys[0] || "");
      setScrollTop(0);
      if (box.current) box.current.scrollTop = 0;
    } catch (e) {
      setError(e.message);
      setRows([]);
    } finally {
      setLoading(false);
    }
  };

  const toggleCol = (c) => setShown((s) => (s.includes(c) ? s.filter((x) => x !== c) : [...s, c]));

  // ----- virtual scrolling: render only the rows in view -----
  const start = Math.max(0, Math.floor(scrollTop / ROW_H) - 5);
  const end = Math.min(rows.length, start + Math.ceil(VIEW_H / ROW_H) + 10);
  const visible = rows.slice(start, end);

  const exportExcel = () => {
    const data = rows.map((r) => Object.fromEntries(cols.map((c) => [c, r[c]])));
    const wb = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(wb, XLSX.utils.json_to_sheet(data), "Report");
    XLSX.writeFile(wb, `${type.toLowerCase()}-report.xlsx`);
  };

  const exportPdf = () => {
    const esc = (s) => cell(s).replace(/&/g, "&amp;").replace(/</g, "&lt;");
    const html = `<html><head><title>${type} report</title><style>
      body{font-family:Arial;font-size:11px}table{border-collapse:collapse;width:100%}
      th,td{border:1px solid #999;padding:4px;text-align:left}th{background:#eee}</style></head><body>
      <h2>${type} report</h2><p>${from || "any"} to ${to || "any"} - ${rows.length} records</p>
      <table><thead><tr>${cols.map((c) => `<th>${esc(c)}</th>`).join("")}</tr></thead><tbody>
      ${rows.map((r) => `<tr>${cols.map((c) => `<td>${esc(r[c])}</td>`).join("")}</tr>`).join("")}
      </tbody></table></body></html>`;
    const w = window.open("", "_blank");
    if (!w) return setError("The browser blocked the print window. Allow pop-ups and try again.");
    w.document.write(html);
    w.document.close();
    w.focus();
    w.print(); // choose "Save as PDF" in the print dialog
  };

  if (ready && !ROLES.includes(role)) {
    return (
      <MainLayout>
        <Alert type="warning" message="Only HR Admin, Finance Admin and Super Admin can open reports." />
      </MainLayout>
    );
  }

  const field = "mt-1 block w-full rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm text-slate-100";

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">Reports</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">Pick filters, generate, choose columns, then export.</p>
      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}

      <div className="mb-5 grid gap-3 rounded-2xl border border-white/10 bg-white/[.03] p-4 sm:grid-cols-2 lg:grid-cols-5">
        <label className="text-xs text-slate-400">Report type
          <select value={type} onChange={(e) => setType(e.target.value)} className={field}>
            <option value="EMPLOYEES">Employees</option>
            <option value="PAYROLL">Payroll</option>
          </select>
        </label>
        <label className="text-xs text-slate-400">From
          <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} className={field} />
        </label>
        <label className="text-xs text-slate-400">To
          <input type="date" value={to} onChange={(e) => setTo(e.target.value)} className={field} />
        </label>
        <label className="text-xs text-slate-400">Department
          <select value={dept} onChange={(e) => setDept(e.target.value)} className={field}>
            <option value="">All departments</option>
            {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
          </select>
        </label>
        <div className="flex items-end">
          <button type="button" onClick={run} disabled={loading} className="w-full rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white disabled:opacity-50">
            {loading ? "Loading..." : "Generate report"}
          </button>
        </div>
      </div>

      {rows.length > 0 && (
        <>
          <div className="mb-4 rounded-2xl border border-white/10 p-4">
            <p className="mb-2 text-sm font-semibold text-slate-200">Columns ({cols.length} of {columns.length})</p>
            <div className="flex flex-wrap gap-x-4 gap-y-2">
              {columns.map((c) => (
                <label key={c} className="flex items-center gap-1.5 text-xs text-slate-300">
                  <input type="checkbox" checked={shown.includes(c)} onChange={() => toggleCol(c)} /> {c}
                </label>
              ))}
            </div>
          </div>

          <div className="mb-4 rounded-2xl border border-white/10 p-4">
            <label className="mb-2 flex items-center gap-2 text-sm font-semibold text-slate-200">
              Chart: records by
              <select value={chartCol} onChange={(e) => setChartCol(e.target.value)} className="rounded-lg border border-white/10 bg-slate-900 px-2 py-1 text-xs font-normal">
                {columns.map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            </label>
            <BarChart rows={rows} column={chartCol} />
          </div>

          <div className="mb-3 flex flex-wrap items-center gap-2">
            <button type="button" onClick={exportExcel} disabled={!cols.length} className="rounded-full bg-green-600 px-5 py-2 text-sm font-semibold text-white disabled:opacity-40">Export Excel</button>
            <button type="button" onClick={exportPdf} disabled={!cols.length} className="rounded-full bg-white/10 px-5 py-2 text-sm text-slate-100 disabled:opacity-40">Export PDF</button>
            <span className="text-xs text-slate-400">{rows.length.toLocaleString("en-IN")} records</span>
          </div>

          <div
            ref={box}
            onScroll={(e) => setScrollTop(e.currentTarget.scrollTop)}
            style={{ height: VIEW_H }}
            className="overflow-auto rounded-2xl border border-white/10"
          >
            <table className="w-full min-w-[700px] text-left text-sm">
              <thead className="sticky top-0 z-10 bg-slate-900 text-xs uppercase text-slate-400">
                <tr>{cols.map((c) => <th key={c} style={{ height: ROW_H }} className="px-3">{c}</th>)}</tr>
              </thead>
              <tbody>
                {start > 0 && <tr style={{ height: start * ROW_H }} aria-hidden="true"><td colSpan={cols.length} /></tr>}
                {visible.map((r, i) => (
                  <tr key={r.id ?? start + i} style={{ height: ROW_H }} className="border-t border-white/10">
                    {cols.map((c) => <td key={c} className="whitespace-nowrap px-3 text-slate-200">{cell(r[c])}</td>)}
                  </tr>
                ))}
                {end < rows.length && <tr style={{ height: (rows.length - end) * ROW_H }} aria-hidden="true"><td colSpan={cols.length} /></tr>}
              </tbody>
            </table>
          </div>
        </>
      )}
      {!loading && rows.length === 0 && <p className="py-10 text-center text-sm text-slate-400">No data yet. Choose filters and click Generate report.</p>}
    </MainLayout>
  );
}
