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
import { shortMonth } from "../../../services/features/utils/payslipMath.js";

const selectClass =
  "rounded-lg border border-white/15 bg-transparent px-3 py-2 text-sm text-slate-100 outline-none focus:ring-2 focus:ring-sky-500";

// rows of the comparison table
const buildRows = (prev, cur) => {
  const rows = [];
  const add = (type, pList, cList) => {
    const names = [...new Set([...pList.map((l) => l.name), ...cList.map((l) => l.name)])];
    names.forEach((name) => {
      const p = pList.find((l) => l.name === name)?.amount ?? null;
      const c = cList.find((l) => l.name === name)?.amount ?? null;
      rows.push({ key: `${type}-${name}`, type, name, prev: p, cur: c, diff: (c ?? 0) - (p ?? 0) });
    });
  };
  add("EARNING", prev.earnings, cur.earnings);
  add("DEDUCTION", prev.deductions, cur.deductions);
  return rows;
};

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

  const rows = useMemo(() => (lines?.ok ? buildRows(lines.prev, lines.cur) : []), [lines]);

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
      <td className={`px-4 py-3 text-right ${tone(type, c - p)}`}>
        {sign(c - p)}
        {formatMoney(Math.abs(c - p))}
      </td>
    </tr>
  );

  return (
    <div>
      <Alert type="error" message={error} />

      {loading && <p className="py-8 text-center text-sm text-slate-400">Loading payslips...</p>}

      {!loading && !error && list.length < 2 && (
        <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-8 text-center text-sm text-slate-400">
          You need at least two payslips to compare. They appear here after payroll is processed.
        </p>
      )}

      {!loading && list.length >= 2 && (
        <>
          <div className="mb-5 flex flex-wrap items-end gap-3">
            <div>
              <label className="mb-1 block text-xs text-slate-400">Previous month</label>
              <select value={prevId} onChange={(e) => setPrevId(e.target.value)} className={selectClass}>
                {list.map((p) => (
                  <option key={p.id} value={p.id} className="text-black">{shortMonth(p.month)}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs text-slate-400">Current month</label>
              <select value={curId} onChange={(e) => setCurId(e.target.value)} className={selectClass}>
                {list.map((p) => (
                  <option key={p.id} value={p.id} className="text-black">{shortMonth(p.month)}</option>
                ))}
              </select>
            </div>
            {busy && <span className="pb-2 text-xs text-slate-400">Loading salary lines...</span>}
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
            <div className="overflow-x-auto rounded-lg border border-white/10">
              <table className="min-w-[520px] w-full text-left text-sm">
                <thead className="bg-[#0f1a2e] text-xs uppercase text-slate-400">
                  <tr>
                    <th className="px-4 py-3">Component</th>
                    <th className="px-4 py-3 text-right">{shortMonth(prev.month)}</th>
                    <th className="px-4 py-3 text-right">{shortMonth(cur.month)}</th>
                    <th className="px-4 py-3 text-right">Change</th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((r) => (
                    <tr key={r.key} className={`border-t border-white/10 ${Math.abs(r.diff) >= 0.005 ? "bg-yellow-500/5" : ""}`}>
                      <td className="px-4 py-3 text-slate-200">
                        {r.name}
                        <span className="ml-2 text-xs text-slate-500">{r.type === "EARNING" ? "Earning" : "Deduction"}</span>
                        {r.prev === null && <span className="ml-2 rounded-full bg-sky-500/15 px-2 py-0.5 text-xs text-sky-300">New</span>}
                        {r.cur === null && <span className="ml-2 rounded-full bg-slate-600/40 px-2 py-0.5 text-xs text-slate-300">Removed</span>}
                      </td>
                      <td className="px-4 py-3 text-right text-slate-300">{r.prev === null ? "—" : formatMoney(r.prev)}</td>
                      <td className="px-4 py-3 text-right text-slate-100">{r.cur === null ? "—" : formatMoney(r.cur)}</td>
                      <td className={`px-4 py-3 text-right font-medium ${tone(r.type, r.diff)}`}>
                        {Math.abs(r.diff) < 0.005 ? "—" : `${sign(r.diff)}${formatMoney(Math.abs(r.diff))}`}
                      </td>
                    </tr>
                  ))}
                  {totalRow("Gross", prev.gross, cur.gross, "EARNING")}
                  {totalRow("Total deductions", prev.deductions, cur.deductions, "DEDUCTION")}
                  {totalRow("Net pay", prev.net, cur.net, "EARNING")}
                </tbody>
              </table>
            </div>
          )}
        </>
      )}
    </div>
  );
}
