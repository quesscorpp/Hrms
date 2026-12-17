"use client";

// S-8.1  Advanced reporting (HR Admin / Finance Admin / Super Admin)
//  - dropdowns: Report type, Department; date range From / To
//  - custom columns: tick the columns you want (table + exports use only those)
//  - chart: Chart.js bar chart, counts per value of any column
//  - virtual scrolling: only the ~20 visible rows exist in the page, so 50,000 rows do not lag
//  - Export modal: PDF (print -> "Save as PDF"), Excel (.xlsx) or CSV, with column choice
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Chart as ChartJS, CategoryScale, LinearScale, BarElement, Tooltip, Legend } from "chart.js";
import { Bar } from "react-chartjs-2";
import ExportOptionsModal from "../components/ExportOptionsModal";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import { ReportSkeleton } from "../components/Skeleton";
import { friendlyError } from "@/services/friendlyError";
import { getDepartments, getReportPage } from "@/services/workflowService";
import { useSession } from "@/services/features/utils/useSession";

const ROLES = ["HR_ADMIN", "FINANCE_ADMIN", "SUPER_ADMIN"];
const ROW_H = 40;
const VIEW_H = 440;
const CARD_PAGE = 25; // phones: rows are shown as cards, 25 at a time
const MAX_PAGES = 40; // safety stop: 40 x 500 = 20,000 rows

const cell = (v) => (v === null || v === undefined ? "" : typeof v === "object" ? JSON.stringify(v) : String(v));

// S-07  Chart.js bar chart: number of records for each value of the chosen column
ChartJS.register(CategoryScale, LinearScale, BarElement, Tooltip, Legend);

function BarChart({ rows, column }) {
  const [narrow, setNarrow] = useState(false);
  useEffect(() => {
    const mq = window.matchMedia("(max-width: 639px)");
    const on = () => setNarrow(mq.matches);
    on();
    mq.addEventListener("change", on);
    return () => mq.removeEventListener("change", on);
  }, []);
  const data = useMemo(() => {
    const counts = {};
    rows.forEach((r) => {
      const k = cell(r[column]) || "(empty)";
      counts[k] = (counts[k] || 0) + 1;
    });
    return Object.entries(counts).sort((a, b) => b[1] - a[1]).slice(0, 10);
  }, [rows, column]);
  if (!data.length) return null;
  return (
    <div className="relative h-64 w-full min-w-0 sm:h-72" style={{ height: narrow ? Math.max(220, data.length * 34) : undefined }} role="img" aria-label={`Count of records by ${column}`}>
      <Bar
        data={{
          labels: data.map((d) => (d[0].length > 22 ? `${d[0].slice(0, 21)}…` : d[0])),
          datasets: [{ label: `Records by ${column}`, data: data.map((d) => d[1]), backgroundColor: "#38bdf8", borderRadius: 6 }],
        }}
        options={{
          responsive: true,
          maintainAspectRatio: false,
          indexAxis: narrow ? "y" : "x", // horizontal bars read better on a phone
          plugins: { legend: { display: false } },
          scales: {
            x: narrow
              ? { beginAtZero: true, ticks: { color: "#94a3b8", precision: 0 }, grid: { color: "rgba(148,163,184,.15)" } }
              : { ticks: { color: "#94a3b8", maxRotation: 45, autoSkip: true }, grid: { display: false } },
            y: narrow
              ? { ticks: { color: "#94a3b8" }, grid: { display: false } }
              : { beginAtZero: true, ticks: { color: "#94a3b8", precision: 0 }, grid: { color: "rgba(148,163,184,.15)" } },
          },
        }}
      />
    </div>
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
  const [loading, setLoading] = useState(true); // true at first: no "No data yet" flash while the first load runs
  const [ran, setRan] = useState(false); // has a report been requested at least once
  const [error, setError] = useState("");
  const [scrollTop, setScrollTop] = useState(0);
  const [exportOpen, setExportOpen] = useState(false);
  const [cardCount, setCardCount] = useState(CARD_PAGE);
  const box = useRef(null);

  useEffect(() => {
    getDepartments().then(setDepartments).catch(() => {});
  }, []);

  const columns = useMemo(() => (rows[0] ? Object.keys(rows[0]).filter((k) => typeof rows[0][k] !== "object") : []), [rows]);
  const cols = columns.filter((c) => shown.includes(c));

  const run = useCallback(async () => {
    if (from && to && from > to) {
      setLoading(false);
      return setError("'From' date must be before 'To' date.");
    }
    setLoading(true);
    setError("");
    try {
      let all = [];
      let page = 0;
      let totalPages = 1;
      do {
        const res = await getReportPage({ reportType: type, fromDate: from, toDate: to, departmentId: dept, page, size: 200 }); // the backend allows at most 200 rows per page
        all = all.concat(res.rows);
        totalPages = res.totalPages;
        page += 1;
      } while (page < totalPages && page < MAX_PAGES);
      setRows(all);
      const keys = all[0] ? Object.keys(all[0]).filter((k) => typeof all[0][k] !== "object") : [];
      setShown(keys);
      setChartCol(keys.find((k) => /department|status|type|category/i.test(k)) || keys[0] || "");
      setScrollTop(0);
      setCardCount(CARD_PAGE);
      if (box.current) box.current.scrollTop = 0;
    } catch (e) {
      setError(friendlyError(e, "Reports"));
      setRows([]);
    } finally {
      setLoading(false);
      setRan(true);
    }
  }, [type, from, to, dept]);

  // show the report when the page opens and again whenever a filter changes
  useEffect(() => {
    queueMicrotask(run);
  }, [run]);

  const toggleCol = (c) => setShown((s) => (s.includes(c) ? s.filter((x) => x !== c) : [...s, c]));

  // ----- virtual scrolling: render only the rows in view -----
  const start = Math.max(0, Math.floor(scrollTop / ROW_H) - 5);
  const end = Math.min(rows.length, start + Math.ceil(VIEW_H / ROW_H) + 10);
  const visible = rows.slice(start, end);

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
      <div className="min-w-0 max-w-full">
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

      {loading && <ReportSkeleton />}

      {!loading && rows.length > 0 && (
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
              <select aria-label="Chart column" value={chartCol} onChange={(e) => setChartCol(e.target.value)} className="rounded-lg border border-white/10 bg-slate-900 px-2 py-1 text-xs font-normal">
                {columns.map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            </label>
            <BarChart rows={rows} column={chartCol} />
          </div>

          <div className="mb-3 flex flex-wrap items-center gap-2">
            <button type="button" onClick={() => setExportOpen(true)} disabled={!cols.length} className="rounded-full bg-green-600 px-5 py-2 text-sm font-semibold text-white disabled:opacity-40">Export (PDF / Excel / CSV)</button>
            <span className="text-xs text-slate-400">{rows.length.toLocaleString("en-IN")} records</span>
          </div>

          {/* phones: one card per record (no sideways scrolling) */}
          <div className="md:hidden">
            <ul className="space-y-2" aria-label="Report records">
              {rows.slice(0, cardCount).map((r, i) => (
                <li key={r.id ?? i} className="rounded-xl border border-white/10 bg-white/5 p-3">
                  <dl className="grid grid-cols-2 gap-x-3 gap-y-1.5 text-xs">
                    {cols.map((c) => (
                      <div key={c} className="min-w-0">
                        <dt className="truncate text-slate-400">{c}</dt>
                        <dd className="break-words text-slate-100">{cell(r[c]) || "—"}</dd>
                      </div>
                    ))}
                  </dl>
                </li>
              ))}
            </ul>
            {cardCount < rows.length && (
              <button type="button" onClick={() => setCardCount((n) => n + CARD_PAGE)} className="mt-3 w-full rounded-full bg-white/10 py-2.5 text-sm text-slate-200">
                Show more ({rows.length - cardCount} left)
              </button>
            )}
          </div>

          <div
            ref={box}
            tabIndex={0}
            role="region"
            aria-label="Report table"
            onScroll={(e) => setScrollTop(e.currentTarget.scrollTop)}
            style={{ height: VIEW_H }}
            className="hidden max-w-full overflow-auto rounded-2xl border border-white/10 md:block"
          >
            <table className="w-full min-w-[700px] text-left text-sm">
              <thead className="sticky top-0 z-10 bg-slate-900 text-xs uppercase text-slate-400">
                <tr>{cols.map((c) => <th scope="col" key={c} style={{ height: ROW_H }} className="px-3">{c}</th>)}</tr>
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
      {!loading && ran && !error && rows.length === 0 && (
        <p className="py-10 text-center text-sm text-slate-400">The backend returned 0 records for these filters. Clear the dates or choose All departments.</p>
      )}
      </div>
      <ExportOptionsModal
        open={exportOpen}
        rows={rows}
        columns={cols.map((c) => ({ key: c, label: c }))}
        fileName={`${type.toLowerCase()}-report`}
        title={`${type} report`}
        onClose={() => setExportOpen(false)}
      />
    </MainLayout>
  );
}
