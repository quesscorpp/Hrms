"use client";

// S-23  Payroll Discrepancy Dashboard
//   GET /api/v1/payroll/reconcile/{month}  (N-28)
//   Chart: Payroll gross vs Attendance-based gross for the employees with the biggest difference.
//   Use it BEFORE locking a month: a difference means something is wrong in attendance or in payroll.
// S-4.2  Employees with a difference are RED. "Recalculate" on a row asks the server to calculate that one employee
//        (POST /payroll/calculate-single/{employeeId}) and "Apply to draft" saves it (PUT /payroll/{id}/adjust).

import { useState, useEffect, useMemo, useCallback } from "react";
import { useRouter } from "next/navigation";
import MainLayout from "../../components/MainLayout";
import PayrollTabs from "../../components/PayrollTabs";
import { AlertCircle, AlertTriangle, CheckCircle2, Loader2 } from "lucide-react";
import { PAYROLL_ROLES, currentMonth, monthLabel, formatMoney } from "@/services/payrollService";
import { isMissingApi } from "@/services/payrollExtraService";
import { getReconciliation } from "@/services/payrollReconcileService";
import { request } from "@/services/api";
import { ENDPOINTS } from "@/services/endpoints";
import { normalizeRecord } from "@/services/payrollService";
import { adjustPayroll } from "@/services/features/payrollDraftService";
import { callApi } from "@/services/features/utils/callApi";
import { getErrorMessage } from "@/services/features/utils/getErrorMessage";
import RecalculateRowButton from "../../components/features/RecalculateRowButton.jsx";

const TOLERANCE = 0.5; // differences below 50 paise are rounding, not errors

function Card({ label, value, tone = "text-slate-100" }) {
  return (
    <div className="rounded-2xl border border-white/10 bg-white/5 p-4">
      <p className="text-xs uppercase tracking-wide text-slate-400">{label}</p>
      <p className={`mt-2 text-2xl font-semibold ${tone}`}>{value}</p>
    </div>
  );
}

export default function DiscrepancyPage() {
  const router = useRouter();
  const [allowed, setAllowed] = useState(false);
  const [month, setMonth] = useState(currentMonth);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [apiMissing, setApiMissing] = useState(false);
  const [onlyDiff, setOnlyDiff] = useState(true);
  const [records, setRecords] = useState({}); // employeeId -> payroll record of the month (id, gross, deductions)
  const [notice, setNotice] = useState("");

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      try {
        const user = JSON.parse(localStorage.getItem("user") || "{}");
        if (PAYROLL_ROLES.includes(user.role)) setAllowed(true);
        else router.replace("/dashboard");
      } catch {
        router.replace("/login");
      }
    });
  }, [router]);

  const load = useCallback(async (keepRows = false) => {
    if (!month) return;
    setLoading(true);
    setError("");
    setApiMissing(false);
    if (!keepRows) setData(null);
    try {
      setData(await getReconciliation(month));
      // the payroll rows of this month: needed to save a correction (the adjust API wants the payroll id)
      try {
        const list = await request(ENDPOINTS.payrollDraftMonth(month));
        const map = {};
        (Array.isArray(list) ? list : []).map(normalizeRecord).forEach((r) => {
          map[String(r.employeeId)] = r;
        });
        setRecords(map);
      } catch {
        setRecords({});
      }
    } catch (err) {
      if (isMissingApi(err)) setApiMissing(true);
      else setError(err.message || "Could not load the reconciliation");
    } finally {
      setLoading(false);
    }
  }, [month]);

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      if (allowed) load();
    });
  }, [allowed, load]);

  // "Apply to draft" in the recalculation window: save the server's numbers through the adjust API
  const applyCalc = async (row, calc) => {
    const rec = records[String(row.employeeId)];
    if (!rec) return { ok: false, error: "No payroll record was found for this employee in this month." };
    const result = await callApi(() =>
      adjustPayroll(rec.id, {
        grossSalary: calc.gross,
        totalDeductions: calc.deductions,
        reason: "Recalculated from the discrepancy dashboard",
      })
    );
    if (result.ok) {
      setNotice(`${row.name}: recalculated and saved. The change is in the audit log.`);
      await load(true);
      return { ok: true };
    }
    return { ok: false, error: getErrorMessage(result) };
  };

  const problems = useMemo(
    () => (data ? data.rows.filter((r) => Math.abs(r.difference) > TOLERANCE) : []),
    [data]
  );
  const shown = useMemo(() => {
    if (!data) return [];
    const list = onlyDiff ? problems : data.rows;
    return [...list].sort((a, b) => Math.abs(b.difference) - Math.abs(a.difference));
  }, [data, problems, onlyDiff]);
  const chartRows = shown.slice(0, 8);
  const maxValue = Math.max(1, ...chartRows.map((r) => Math.max(r.payroll, r.attendance)));
  const totalDiff = data ? data.totalPayroll - data.totalAttendance : 0;

  if (!allowed) return null;

  return (
    <MainLayout>
      <div className="mb-6">
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">
          Payroll Discrepancy
        </h1>
        <p className="mt-3 text-sm text-slate-400">
          Compare the salary calculated by Payroll with the salary based on Attendance. Check this before locking a month.
        </p>
      </div>

      <PayrollTabs />

      <div className="mb-6 flex flex-wrap items-end gap-4">
        <div>
          <label htmlFor="dmonth" className="mb-1.5 block text-xs text-slate-400">Payroll month</label>
          <input
            id="dmonth"
            type="month"
            value={month}
            onChange={(e) => setMonth(e.target.value)}
            className="rounded-xl border border-white/10 bg-slate-900/60 px-4 py-2.5 text-sm text-white outline-none focus:border-sky-500"
          />
        </div>
        <label className="flex items-center gap-2 pb-2.5 text-sm text-slate-300">
          <input type="checkbox" checked={onlyDiff} onChange={(e) => setOnlyDiff(e.target.checked)} />
          Show only employees with a difference
        </label>
      </div>

      {apiMissing && (
        <div className="mb-5 flex items-start gap-3 rounded-xl border border-orange-500/30 bg-orange-500/10 px-4 py-3 text-sm text-orange-200">
          <AlertTriangle size={16} className="mt-0.5 shrink-0" />
          <span>No reconciliation exists for {monthLabel(month)} yet. Process the payroll of this month first.</span>
        </div>
      )}
      {notice && (
        <div role="status" className="mb-5 flex items-center gap-3 rounded-xl border border-green-500/30 bg-green-500/10 px-4 py-3 text-sm text-green-200">
          <CheckCircle2 size={16} className="shrink-0" /> {notice}
        </div>
      )}
      {error && (
        <div className="mb-5 flex items-center gap-3 rounded-xl border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-300">
          <AlertCircle size={16} className="shrink-0" /> {error}
        </div>
      )}

      {loading && (
        <p className="flex items-center gap-2 text-sm text-slate-400">
          <Loader2 size={16} className="animate-spin" /> Loading...
        </p>
      )}

      {data && !data.recognised && (
        <div className="rounded-2xl border border-orange-500/30 bg-orange-500/10 p-4 text-sm text-orange-100">
          <p className="mb-2 font-semibold">The backend reply has field names this page does not know yet.</p>
          <p className="mb-2">Send this text to Srilekha / Claude - only one small mapping has to be added in services/payrollReconcileService.js.</p>
          <pre className="max-h-64 overflow-auto rounded-lg bg-black/30 p-3 text-xs">{JSON.stringify(data.raw, null, 2)}</pre>
        </div>
      )}

      {data && data.recognised && (
        <>
          <div className="mb-6 grid grid-cols-2 gap-4 lg:grid-cols-4">
            <Card label="Payroll gross" value={formatMoney(data.totalPayroll)} />
            <Card label="Attendance-based gross" value={formatMoney(data.totalAttendance)} />
            <Card
              label="Difference"
              value={formatMoney(totalDiff)}
              tone={Math.abs(totalDiff) > TOLERANCE ? "text-orange-300" : "text-green-300"}
            />
            <Card label="Employees with a difference" value={problems.length} tone={problems.length ? "text-orange-300" : "text-green-300"} />
          </div>

          {problems.length === 0 && data.rows.length > 0 && (
            <p className="mb-6 flex items-center gap-2 rounded-xl border border-green-500/30 bg-green-500/10 px-4 py-3 text-sm text-green-200">
              <CheckCircle2 size={16} /> Everything matches. It is safe to lock this month.
            </p>
          )}

          {chartRows.length > 0 && (
            <div className="mb-6 rounded-2xl border border-white/10 bg-white/5 p-5">
              <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
                <h2 className="font-semibold text-slate-100">Biggest differences</h2>
                <div className="flex gap-4 text-xs text-slate-400">
                  <span className="flex items-center gap-1.5"><i className="inline-block h-2.5 w-2.5 rounded-sm bg-sky-400" /> Payroll</span>
                  <span className="flex items-center gap-1.5"><i className="inline-block h-2.5 w-2.5 rounded-sm bg-orange-400" /> Attendance</span>
                </div>
              </div>
              <div className="space-y-4">
                {chartRows.map((r) => (
                  <div key={r.key}>
                    <div className="mb-1 flex justify-between text-xs">
                      <span className="font-medium text-slate-200">{r.name}</span>
                      <span className={Math.abs(r.difference) > TOLERANCE ? "text-orange-300" : "text-green-300"}>
                        {r.difference > 0 ? "+" : ""}{formatMoney(r.difference)}
                      </span>
                    </div>
                    <div className="space-y-1">
                      <div className="h-2.5 rounded-full bg-white/5">
                        <div className="h-2.5 rounded-full bg-sky-400" style={{ width: `${(r.payroll / maxValue) * 100}%` }} />
                      </div>
                      <div className="h-2.5 rounded-full bg-white/5">
                        <div className="h-2.5 rounded-full bg-orange-400" style={{ width: `${(r.attendance / maxValue) * 100}%` }} />
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          <div className="rounded-2xl border border-white/10 bg-white/5">
            <div className="border-b border-white/10 px-5 py-4">
              <h2 className="font-semibold text-slate-100">Employees ({shown.length})</h2>
            </div>
            {shown.length === 0 ? (
              <p className="px-5 py-8 text-center text-sm text-slate-400">No employees to show.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full min-w-[640px] text-sm">
                  <thead className="text-left text-xs uppercase tracking-wide text-slate-500">
                    <tr>
                      <th className="px-5 py-3 font-medium">Employee</th>
                      <th className="px-5 py-3 text-right font-medium">Payroll</th>
                      <th className="px-5 py-3 text-right font-medium">Attendance</th>
                      <th className="px-5 py-3 text-right font-medium">Difference</th>
                      <th className="px-5 py-3 font-medium">Note</th>
                      <th className="px-5 py-3 text-right font-medium">Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    {shown.map((r) => {
                      const bad = Math.abs(r.difference) > TOLERANCE;
                      const rec = records[String(r.employeeId)];
                      return (
                      <tr key={r.key} className={`border-t border-white/10 ${bad ? "bg-red-500/10 hover:bg-red-500/15" : "hover:bg-white/5"}`}>
                        <td className={`px-5 py-3 font-medium ${bad ? "text-red-200" : "text-slate-100"}`}>{r.name}</td>
                        <td className="px-5 py-3 text-right text-slate-300">{formatMoney(r.payroll)}</td>
                        <td className="px-5 py-3 text-right text-slate-300">{formatMoney(r.attendance)}</td>
                        <td className={`px-5 py-3 text-right font-semibold ${bad ? "text-red-300" : "text-green-300"}`}>
                          {formatMoney(r.difference)}
                        </td>
                        <td className="px-5 py-3 text-slate-400">{r.reason || (bad ? "Check attendance / LOP" : "Match")}</td>
                        <td className="whitespace-nowrap px-5 py-3 text-right">
                          {bad && (
                            <RecalculateRowButton
                              row={{ employeeId: r.employeeId, name: r.name, gross: rec?.gross ?? r.payroll, deductions: rec?.deductions ?? 0 }}
                              month={month}
                              canApply
                              onApply={applyCalc}
                            />
                          )}
                        </td>
                      </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </MainLayout>
  );
}
