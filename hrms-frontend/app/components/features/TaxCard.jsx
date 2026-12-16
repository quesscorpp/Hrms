"use client";

// T-24  Employee self-service Tax Card: Year-to-Date Tax, PF and ESI with a progress bar toward the annual limit.
//  1. GET /payslips/ytd?employeeId=&financialYear=2026-27   (preferred, one call)
//  2. if that API is not ready: the payslips of the financial year are added up on the screen
//     (needs GET /payslips/{id} for the PF / ESI / Tax lines)
//  Annual limits: PF   = PF % x 15,000 wage ceiling x 12 months   (12%  -> 21,600)
//                 ESI  = ESI % x gross threshold x 12 months      (1.75% of 21,000 -> 4,410)
//                 Tax  = only when the backend sends annualTaxLimit
import { useEffect, useMemo, useState } from "react";
import Alert from "./Alert.jsx";
import { CardGridSkeleton } from "../Skeleton.js";
import {
  getPayslips,
  getPayslipDetail,
  getYtdSummary,
  getStatutoryRules,
  normalizePayslips,
  normalizeDetail,
  normalizeRules,
} from "../../../services/features/payslipService.js";
import { callApi } from "../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../services/features/utils/getErrorMessage.js";
import { formatMoney } from "../../../services/features/utils/salaryHelpers.js";
import { currentFinancialYear, financialYearOf, sumLines } from "../../../services/features/utils/payslipMath.js";

const PF_WAGE_CEILING = 15000;
const num = (v) => {
  const n = Number(v);
  return Number.isFinite(n) ? n : 0;
};

function Meter({ title, used, limit, note }) {
  const raw = limit > 0 ? (Math.max(0, used) / limit) * 100 : 0;
  const pct = Math.min(100, raw); // bar width = exact share of the annual limit
  const pctText = raw > 0 && raw < 1 ? "<1" : String(Math.round(raw * 10) / 10).replace(/\.0$/, "");
  const over = limit > 0 && used > limit;
  const color = over ? "bg-red-500" : pct >= 80 ? "bg-orange-500" : "bg-green-600";
  return (
    <div className="rounded-xl border border-white/10 bg-white/5 p-4">
      <div className="mb-1 flex items-baseline justify-between gap-2">
        <h3 className="text-sm font-semibold text-slate-100">{title}</h3>
        <p className="text-lg font-bold text-sky-300">{formatMoney(used)}</p>
      </div>
      {limit > 0 ? (
        <>
          <div
            role="progressbar"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={Math.round(pct)}
            aria-valuetext={`${pctText}% of the annual limit`}
            aria-label={`${title} used`}
            className="mt-2 h-2.5 w-full overflow-hidden rounded-full bg-white/10"
          >
            <div className={`h-2.5 rounded-full transition-all ${color}`} style={{ width: `${pct}%` }} />
          </div>
          <p className="mt-1.5 text-xs text-slate-400">
            {pctText}% of the annual limit {formatMoney(limit)}
            {over && <span className="ml-1 text-red-300">- limit crossed</span>}
          </p>
        </>
      ) : (
        <p className="mt-2 text-xs text-slate-500">{note || "No annual limit available."}</p>
      )}
    </div>
  );
}

export default function TaxCard({ employeeId }) {
  const [years, setYears] = useState([]);
  const [fy, setFy] = useState(currentFinancialYear());
  const [payslips, setPayslips] = useState([]);
  const [rules, setRules] = useState(null);
  const [ytd, setYtd] = useState(null); // { tax, pf, esi, months, annualTaxLimit, source }
  const [loading, setLoading] = useState(true);
  const [payslipsReady, setPayslipsReady] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  // payslips (to know the years) + statutory rules (for the limits)
  useEffect(() => {
    if (!employeeId) {
      queueMicrotask(() => setLoading(false)); // deferred one tick (lint: set-state-in-effect)
      return;
    }
    (async () => {
      const [p, r] = await Promise.all([callApi(() => getPayslips(employeeId)), callApi(() => getStatutoryRules())]);
      if (r.ok) setRules(normalizeRules(r.data));
      if (p.ok) {
        const l = normalizePayslips(p.data);
        setPayslips(l);
        const ys = [...new Set([currentFinancialYear(), ...l.map((x) => financialYearOf(x.month))])].sort().reverse();
        setYears(ys);
        setPayslipsReady(true);
      } else {
        setError(
          (p.status === 404 || /no static resource|not found/i.test(getErrorMessage(p)))
            ? "Payslips are not available yet: the backend payslip API (GET /api/v1/payslips) is not ready."
            : getErrorMessage(p)
        );
        setLoading(false);
      }
    })();
  }, [employeeId]);

  // the numbers of the chosen financial year
  useEffect(() => {
    if (!employeeId || error || !payslipsReady) return;
    let off = false;
    (async () => {
      setLoading(true);
      setNotice("");
      const r = await callApi(() => getYtdSummary(employeeId, fy));
      if (off) return;
      if (r.ok && r.data) {
        const d = r.data;
        setYtd({
          tax: num(d.ytdTax ?? d.tax),
          pf: num(d.ytdPf ?? d.pf),
          esi: num(d.ytdEsi ?? d.esi),
          months: num(d.monthsProcessed ?? d.months),
          annualTaxLimit: num(d.annualTaxLimit),
          annualPfLimit: num(d.annualPfLimit),
          annualEsiLimit: num(d.annualEsiLimit),
          source: "server",
        });
        setLoading(false);
        return;
      }

      // fallback: add up the payslips of this financial year
      const mine = payslips.filter((p) => financialYearOf(p.month) === fy);
      const details = await Promise.all(mine.map((p) => callApi(() => getPayslipDetail(p.id))));
      if (off) return;
      const parsed = details.map((x) => (x.ok ? normalizeDetail(x.data) : null));
      if (mine.length > 0 && parsed.every((d) => d && d.hasLines)) {
        const all = parsed.flatMap((d) => d.deductions);
        setYtd({ tax: sumLines(all, "tax"), pf: sumLines(all, "pf"), esi: sumLines(all, "esi"), months: mine.length, source: "payslips" });
        setNotice("The year-to-date API is not ready, so these totals are added up from your payslips.");
      } else if (mine.length === 0) {
        setYtd({ tax: 0, pf: 0, esi: 0, months: 0, source: "none" });
      } else {
        setYtd(null);
        setNotice(
          "The year-to-date numbers are not available yet: the backend needs GET /api/v1/payslips/ytd (or the payslip detail API) for this card."
        );
      }
      setLoading(false);
    })();
    return () => {
      off = true;
    };
  }, [employeeId, fy, payslips, error, payslipsReady]);

  const limits = useMemo(
    () => ({
      pf: ytd?.annualPfLimit || (rules ? (rules.pfPercent / 100) * PF_WAGE_CEILING * 12 : 0),
      esi: ytd?.annualEsiLimit || (rules ? (rules.esiPercent / 100) * rules.esiGrossThreshold * 12 : 0),
      tax: ytd?.annualTaxLimit || 0,
    }),
    [ytd, rules]
  );

  if (!employeeId) {
    return (
      <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-6 text-center text-sm text-slate-400">
        Your login is not linked to an employee record, so there is no tax card to show.
      </p>
    );
  }

  return (
    <div>
      <Alert type="error" message={error} />
      <Alert type="warning" message={notice} />

      <div className="mb-5 flex flex-wrap items-end gap-3">
        <div>
          <label htmlFor="tax-fy" className="mb-1 block text-xs text-slate-400">Financial year (April - March)</label>
          <select
            id="tax-fy"
            value={fy}
            onChange={(e) => setFy(e.target.value)}
            className="rounded-lg border border-white/15 bg-transparent px-3 py-2 text-sm text-slate-100 outline-none focus:ring-2 focus:ring-sky-500"
          >
            {(years.length ? years : [fy]).map((y) => (
              <option key={y} value={y} className="text-black">{y}</option>
            ))}
          </select>
        </div>
        {ytd && <p className="pb-2 text-sm text-slate-400">{ytd.months} month(s) of payroll in this year</p>}
      </div>

      {loading && <CardGridSkeleton cards={3} label="Loading year-to-date totals" />}

      {!loading && ytd && (
        <div className="grid gap-4 md:grid-cols-3">
          <Meter title="Tax (year to date)" used={ytd.tax} limit={limits.tax} note="The backend has not sent an annual tax limit." />
          <Meter title="PF (year to date)" used={ytd.pf} limit={limits.pf} />
          <Meter title="ESI (year to date)" used={ytd.esi} limit={limits.esi} note="ESI is not deducted above the gross-salary threshold." />
        </div>
      )}
    </div>
  );
}
