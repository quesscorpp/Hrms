"use client";

// T-22  Payslip comparison: Current month next to the Previous month, changes highlighted.
//  - the month lists come from  GET /payslips?employeeId=
//  - the salary lines come from GET /payslips/{id}  (earnings + deductions). If that API is not ready,
//    only the totals (Gross, Deductions, Net) are compared and a note says so.
import { useEffect, useMemo, useState } from "react";
import Alert from "./Alert.jsx";
import {
  getPayslips,
  getPayslipDetail,
  normalizePayslips,
  normalizeDetail,
} from "../../../services/features/payslipService.js";
import { callApi } from "../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../services/features/utils/getErrorMessage.js";
import { formatMoney } from "../../../services/features/utils/salaryHelpers.js";
import { shortMonth, buildComparisonRows } from "../../../services/features/utils/payslipMath.js";
import { ListSkeleton } from "../Skeleton.js";

const selectClass =
  "rounded-lg border border-white/15 bg-transparent px-3 py-2 text-sm text-slate-100 outline-none focus:ring-2 focus:ring-sky-500";

// good change = more earnings or fewer deductions
const tone = (type, diff) => {
  if (Math.abs(diff) < 0.005) return "text-slate-400";
  const good = type === "EARNING" ? diff > 0 : diff < 0;
  return good ? "text-green-300" : "text-red-300";
};
const sign = (d) => (d > 0 ? "+" : d < 0 ? "-" : "");

export default function PayslipComparison({ employeeId }) {
  const [list, setList] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [curId, setCurId] = useState("");
  const [prevId, setPrevId] = useState("");
  const [lines, setLines] = useState(null); // { prev, cur, ok }
  const [busy, setBusy] = useState(false);
  const [onlyChanged, setOnlyChanged] = useState(false);

  useEffect(() => {
    if (!employeeId) {
      queueMicrotask(() => setLoading(false)); // deferred one tick (lint: set-state-in-effect)
      return;
    }
    (async () => {
      const r = await callApi(() => getPayslips(employeeId));
      if (r.ok) {
        const l = normalizePayslips(r.data);
        setList(l);
        if (l[0]) setCurId(String(l[0].id));
        if (l[1]) setPrevId(String(l[1].id));
      } else {
        setError(
          (r.status === 404 || /no static resource|not found/i.test(getErrorMessage(r)))
            ? "Payslips are not available yet: the backend payslip API (GET /api/v1/payslips) is not ready."
            : getErrorMessage(r)
        );
      }
      setLoading(false);
    })();
  }, [employeeId]);

  const cur = list.find((p) => String(p.id) === curId);
  const prev = list.find((p) => String(p.id) === prevId);

  // salary lines of both payslips
  useEffect(() => {
    if (!cur || !prev) {
      queueMicrotask(() => setLines(null)); // deferred one tick (lint: set-state-in-effect)
      return;
    }
    let off = false;
    (async () => {
      setBusy(true);
      const [a, b] = await Promise.all([callApi(() => getPayslipDetail(prev.id)), callApi(() => getPayslipDetail(cur.id))]);
      if (off) return;
      if (a.ok && b.ok) {
        const pd = normalizeDetail(a.data);
        const cd = normalizeDetail(b.data);
        setLines({ ok: pd.hasLines || cd.hasLines, prev: pd, cur: cd });
      } else setLines({ ok: false });
      setBusy(false);
    })();
    return () => {
      off = true;
    };
  }, [cur, prev]);

  const allRows = useMemo(() => (lines?.ok ? buildComparisonRows(lines.prev, lines.cur) : []), [lines]);
  const rows = onlyChanged ? allRows.filter((r) => r.changed) : allRows;
  const changedCount = allRows.filter((r) => r.changed).length;

  if (!employeeId) {
    return (
      <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-6 text-center text-sm text-slate-400">
        Your login is not linked to an employee record, so there is nothing to compare.
      </p>
    );
  }

  const totalRow = (label, p, c, type) => (
    <tr className="border-t border-white/10 bg-white/5 font-semibold">
      <td className="px-4 py-3 text-slate-100">{label}</td>
      <td className="px-4 py-3 text-right text-slate-300">{formatMoney(p)}</td>
      <td className="px-4 py-3 text-right text-slate-100">{formatMoney(c)}</td>
      <td className={`px-4 py-3 text-right ${Math.abs(c - p) >= 0.005 ? "cmp-changed" : tone(type, c - p)}`}>
        {sign(c - p)}
        {formatMoney(Math.abs(c - p))}
      </td>
    </tr>
  );

  return (
    <div>
      <Alert type="error" message={error} />

      {loading && <ListSkeleton rows={3} label="Loading payslips" />}

      {!loading && !error && list.length < 2 && (
        <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-8 text-center text-sm text-slate-400">
          You need at least two payslips to compare. They appear here after payroll is processed.
        </p>
      )}

      {!loading && list.length >= 2 && (
        <>
          <div className="mb-5 grid grid-cols-1 items-end gap-3 sm:flex sm:flex-wrap">
            <div>
              <label htmlFor="cmp-prev" className="mb-1 block text-xs text-slate-400">Previous month</label>
              <select id="cmp-prev" value={prevId} onChange={(e) => setPrevId(e.target.value)} className={selectClass}>
                {list.map((p) => (
                  <option key={p.id} value={p.id} className="text-black">{shortMonth(p.month)}</option>
                ))}
              </select>
            </div>
            <div>
              <label htmlFor="cmp-cur" className="mb-1 block text-xs text-slate-400">Current month</label>
              <select id="cmp-cur" value={curId} onChange={(e) => setCurId(e.target.value)} className={selectClass}>
                {list.map((p) => (
                  <option key={p.id} value={p.id} className="text-black">{shortMonth(p.month)}</option>
                ))}
              </select>
            </div>
            <label className="flex items-center gap-2 pb-2 text-sm text-slate-300">
              <input type="checkbox" checked={onlyChanged} onChange={(e) => setOnlyChanged(e.target.checked)} />
              Show only changes{lines?.ok ? ` (${changedCount})` : ""}
            </label>
            {busy && <span role="status" className="pb-2 text-xs text-slate-400">Loading salary lines...</span>}
          </div>

          {cur && prev && (
            <div className="mb-5 grid grid-cols-2 gap-3 sm:grid-cols-3">
              {[
                ["Net pay", prev.net, cur.net, "EARNING"],
                ["Gross", prev.gross, cur.gross, "EARNING"],
                ["Deductions", prev.deductions, cur.deductions, "DEDUCTION"],
              ].map(([label, p, c, type]) => (
                <div key={label} className="rounded-xl border border-white/10 bg-white/5 p-3">
                  <p className="text-xs text-slate-400">{label}</p>
                  <p className="text-lg font-semibold text-slate-100">{formatMoney(c)}</p>
                  <p className={`text-xs ${tone(type, c - p)}`}>
                    {sign(c - p)}{formatMoney(Math.abs(c - p))} vs {shortMonth(prev.month)}
                  </p>
                </div>
              ))}
            </div>
          )}

          {lines && !lines.ok && (
            <Alert
              type="warning"
              message="The salary lines (Basic, HRA, PF ...) are not available yet: the backend payslip detail API (GET /api/v1/payslips/{id}) is not ready. Only the totals are compared."
            />
          )}

          {cur && prev && (
            <>
              {/* phones: one card per component, Previous | Current side by side, no sideways scroll */}
              <ul className="space-y-2 md:hidden" aria-label="Payslip comparison">
                {rows.map((r) => (
                  <li key={r.key} className="rounded-xl border border-white/10 bg-white/5 p-3">
                    <p className="mb-2 flex flex-wrap items-center gap-2 text-sm font-medium text-slate-100">
                      {r.name}
                      <span className="text-xs font-normal text-slate-400">{r.type === "EARNING" ? "Earning" : "Deduction"}</span>
                      {r.changed && <span className="cmp-changed rounded-full px-2 py-0.5 text-xs font-semibold">Changed</span>}
                    </p>
                    <div className="grid grid-cols-2 gap-2 text-sm">
                      <div className="rounded-lg bg-white/5 p-2">
                        <p className="text-xs text-slate-400">{shortMonth(prev.month)}</p>
                        <p className="text-slate-200">{r.prev === null ? "—" : formatMoney(r.prev)}</p>
                      </div>
                      <div className={`rounded-lg p-2 ${r.changed ? "cmp-changed" : "bg-white/5"}`}>
                        <p className="text-xs opacity-80">{shortMonth(cur.month)}</p>
                        <p className="font-semibold">{r.cur === null ? "—" : formatMoney(r.cur)}</p>
                        {r.changed && <p className="text-xs">{sign(r.diff)}{formatMoney(Math.abs(r.diff))}</p>}
                      </div>
                    </div>
                  </li>
                ))}
                {rows.length === 0 && lines?.ok && <li className="py-6 text-center text-sm text-slate-400">No changes between these months.</li>}
                {[["Gross", prev.gross, cur.gross, "EARNING"], ["Total deductions", prev.deductions, cur.deductions, "DEDUCTION"], ["Net pay", prev.net, cur.net, "EARNING"]].map(([label, p, c]) => (
                  <li key={label} className={`flex items-center justify-between rounded-xl border border-white/10 p-3 text-sm font-semibold ${Math.abs(c - p) >= 0.005 ? "cmp-changed" : "bg-white/5"}`}>
                    <span>{label}</span>
                    <span>{formatMoney(p)} → {formatMoney(c)}</span>
                  </li>
                ))}
              </ul>

              <div className="hidden overflow-x-auto rounded-lg border border-white/10 md:block">
                <table className="w-full text-left text-sm">
                  <caption className="sr-only">Payslip comparison, changed values are highlighted</caption>
                  <thead className="bg-[#0f1a2e] text-xs uppercase text-slate-400">
                    <tr>
                      <th scope="col" className="px-4 py-3">Component</th>
                      <th scope="col" className="px-4 py-3 text-right">{shortMonth(prev.month)}</th>
                      <th scope="col" className="px-4 py-3 text-right">{shortMonth(cur.month)}</th>
                      <th scope="col" className="px-4 py-3 text-right">Change</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((r) => (
                      <tr key={r.key} className="border-t border-white/10">
                        <td className="px-4 py-3 text-slate-200">
                          {r.name}
                          <span className="ml-2 text-xs text-slate-400">{r.type === "EARNING" ? "Earning" : "Deduction"}</span>
                          {r.prev === null && <span className="ml-2 rounded-full bg-sky-500/15 px-2 py-0.5 text-xs text-sky-300">New</span>}
                          {r.cur === null && <span className="ml-2 rounded-full bg-slate-600/40 px-2 py-0.5 text-xs text-slate-300">Removed</span>}
                        </td>
                        <td className="px-4 py-3 text-right text-slate-300">{r.prev === null ? "—" : formatMoney(r.prev)}</td>
                        <td className={`px-4 py-3 text-right ${r.changed ? "cmp-changed font-semibold" : "text-slate-100"}`}>{r.cur === null ? "—" : formatMoney(r.cur)}</td>
                        <td className={`px-4 py-3 text-right font-medium ${r.changed ? "cmp-changed" : "text-slate-400"}`}>
                          {r.changed ? <>{sign(r.diff)}{formatMoney(Math.abs(r.diff))}<span className="sr-only"> (changed)</span></> : "—"}
                        </td>
                      </tr>
                    ))}
                    {totalRow("Gross", prev.gross, cur.gross, "EARNING")}
                    {totalRow("Total deductions", prev.deductions, cur.deductions, "DEDUCTION")}
                    {totalRow("Net pay", prev.net, cur.net, "EARNING")}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </>
      )}
    </div>
  );
}
