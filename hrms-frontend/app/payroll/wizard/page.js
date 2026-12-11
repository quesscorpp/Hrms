"use client";

// S-24  Multi-step Payroll Wizard
//   1. Select Month    - pick the month, see / create its batch
//   2. Validate Data   - checks BEFORE processing (employees, bank / PAN data, previous month)
//   3. Review Errors   - the problems found in step 2; the person decides to continue or go back
//   4. Confirm Process - POST /payroll/process/{month}, progress, result, failed employees
//
// Uses only APIs that exist today: batches (N-18/19), employees list, process (V-21..V-25).
// The strict validation rules (N-24) will run on the backend later; this page shows the same kind of
// problems earlier so HR can fix them first.

import { useState, useEffect, useCallback } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import MainLayout from "../../components/MainLayout";
import PayrollTabs from "../../components/PayrollTabs";
import {
  AlertCircle,
  AlertTriangle,
  CheckCircle2,
  Loader2,
  Plus,
  ArrowLeft,
  ArrowRight,
  Play,
} from "lucide-react";
import { request } from "@/services/api";
import { ENDPOINTS } from "@/services/endpoints";
import { PAYROLL_ROLES, currentMonth, monthLabel, formatMoney } from "@/services/payrollService";
import { processPayrollFull, getProcessStatus } from "@/services/payrollExtraService";
import { getBatch, createBatch } from "@/services/payrollBatchService";
import { canSeeNet, MASK } from "@/services/payrollRoleView";

const STEPS = ["Select Month", "Validate Data", "Review Errors", "Confirm Process"];
const PAN_FORMAT = /^[A-Z]{5}[0-9]{4}[A-Z]$/;

const firstValue = (obj, keys) => {
  for (const k of keys) if (obj && Object.prototype.hasOwnProperty.call(obj, k)) return { has: true, value: obj[k] };
  return { has: false, value: "" };
};
const empName = (e) =>
  `${e.firstName || ""} ${e.lastName || ""}`.trim() || e.fullName || e.name || `Employee ${e.id}`;
const prevMonthOf = (month) => {
  const [y, m] = month.split("-").map(Number);
  const d = new Date(y, m - 2, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
};

function Stepper({ step }) {
  return (
    <ol className="mb-6 flex flex-wrap items-center gap-2 text-xs font-semibold">
      {STEPS.map((name, i) => {
        const n = i + 1;
        const done = step > n;
        const active = step === n;
        return (
          <li key={name} className="flex items-center gap-2">
            <span
              className={`flex items-center gap-2 rounded-full px-3 py-1.5 ${
                active
                  ? "bg-green-500 text-white"
                  : done
                  ? "bg-green-500/20 text-green-300"
                  : "bg-white/5 text-slate-500"
              }`}
            >
              <span className="flex h-5 w-5 items-center justify-center rounded-full bg-black/20 text-[11px]">
                {done ? "✓" : n}
              </span>
              {name}
            </span>
            {n < STEPS.length && <span className="text-slate-600">&rarr;</span>}
          </li>
        );
      })}
    </ol>
  );
}

export default function PayrollWizardPage() {
  const router = useRouter();
  const [allowed, setAllowed] = useState(false);

  const [fullView, setFullView] = useState(false); // S-25: Finance sees deductions / net, HR sees gross only
  const [step, setStep] = useState(1);
  const [month, setMonth] = useState(currentMonth);
  const [batch, setBatch] = useState(null);
  const [batchLoading, setBatchLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const [validating, setValidating] = useState(false);
  const [issues, setIssues] = useState([]); // { level: "error" | "warning", text }
  const [activeCount, setActiveCount] = useState(0);
  const [acknowledged, setAcknowledged] = useState(false);

  const [processing, setProcessing] = useState(false);
  const [progress, setProgress] = useState(null);
  const [result, setResult] = useState(null);

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      try {
        const user = JSON.parse(localStorage.getItem("user") || "{}");
        setFullView(canSeeNet(user.role));
        if (PAYROLL_ROLES.includes(user.role)) setAllowed(true);
        else router.replace("/dashboard");
      } catch {
        router.replace("/login");
      }
    });
  }, [router]);

  const loadBatch = useCallback(async () => {
    if (!month) return;
    setBatchLoading(true);
    setError("");
    try {
      setBatch(await getBatch(month));
    } catch (err) {
      setBatch(null);
      setError(err.message || "Could not load the batch of this month");
    } finally {
      setBatchLoading(false);
    }
  }, [month]);

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      if (allowed && step === 1) loadBatch();
    });
  }, [allowed, step, loadBatch]);

  const status = batch?.status || "";
  const monthClosed = status === "APPROVED" || status === "LOCKED";

  // ---- step 1 -> 2 : make sure the batch exists, then validate ----
  const goValidate = async () => {
    setError("");
    if (!batch) {
      setBusy(true);
      try {
        setBatch(await createBatch(month));
      } catch (err) {
        setError(err.message || "Could not create the batch");
        setBusy(false);
        return;
      }
      setBusy(false);
    }
    setStep(2);
    runValidation();
  };

  // ---- step 2 : checks ----
  const runValidation = useCallback(async () => {
    setValidating(true);
    setAcknowledged(false);
    const found = [];
    try {
      const data = await request(ENDPOINTS.employees);
      const all = Array.isArray(data) ? data : data?.content ?? [];
      const active = all.filter((e) => !e.status || String(e.status).toUpperCase() === "ACTIVE");
      setActiveCount(active.length);

      if (active.length === 0) {
        found.push({ level: "error", text: "There are no active employees to process." });
      }

      // bank account / PAN: only checked when the employee API really sends the field
      // S-FE1 (Srilekha): the API now masks bank / PAN for non-HR viewers (row.masked === true).
      // A masked value cannot be format-checked, so only unmasked rows are checked.
      const checkable = active.filter((e) => !e.masked);
      const sample = checkable[0] || {};
      const bankKeys = ["bankAccountNumber", "bankAccount", "accountNumber"];
      const panKeys = ["panNumber", "pan"];
      if (firstValue(sample, bankKeys).has) {
        checkable.forEach((e) => {
          if (!String(firstValue(e, bankKeys).value || "").trim())
            found.push({ level: "error", text: `${empName(e)}: bank account is missing.` });
        });
      }
      if (firstValue(sample, panKeys).has) {
        checkable.forEach((e) => {
          const pan = String(firstValue(e, panKeys).value || "").trim().toUpperCase();
          if (pan && !PAN_FORMAT.test(pan))
            found.push({ level: "error", text: `${empName(e)}: PAN "${pan}" has an invalid format.` });
        });
      }
    } catch (err) {
      found.push({ level: "warning", text: `Employee data could not be checked: ${err.message}` });
    }

    // previous month should be finished first
    try {
      const prev = await getBatch(prevMonthOf(month));
      if (prev && prev.status !== "LOCKED")
        found.push({
          level: "warning",
          text: `The previous month (${monthLabel(prevMonthOf(month))}) is ${prev.status}, not Locked yet.`,
        });
    } catch {
      /* no information about the previous month - not a problem */
    }

    setIssues(found);
    setValidating(false);
  }, [month]);

  const errorCount = issues.filter((i) => i.level === "error").length;
  const warningCount = issues.length - errorCount;

  // ---- step 4 : process ----
  useEffect(() => {
    if (!processing) {
      queueMicrotask(() => setProgress(null)); // deferred one tick (lint: set-state-in-effect)
      return;
    }
    let stop = false;
    const tick = async () => {
      try {
        const s = await getProcessStatus(month);
        if (!stop && s.percent !== null) setProgress(s);
      } catch {
        /* no status API -> moving bar */
      }
    };
    tick();
    const timer = setInterval(tick, 1500);
    return () => {
      stop = true;
      clearInterval(timer);
    };
  }, [processing, month]);

  const confirmProcess = async () => {
    if (processing) return;
    setProcessing(true);
    setError("");
    setResult(null);
    try {
      const data = await processPayrollFull(month);
      setResult({ month, ...data });
      try {
        sessionStorage.setItem(`payroll-errors-${month}`, JSON.stringify(data.errors));
      } catch {
        /* storage blocked */
      }
      loadBatch();
    } catch (err) {
      setError(err.message || "Payroll processing failed");
    } finally {
      setProcessing(false);
    }
  };

  const restart = () => {
    setStep(1);
    setResult(null);
    setIssues([]);
    setError("");
  };

  if (!allowed) return null;

  const label = monthLabel(month);
  const percent = progress?.percent ?? null;

  return (
    <MainLayout>
      <style>{`
        @keyframes wizSlide { 0% { transform: translateX(-100%); } 100% { transform: translateX(350%); } }
      `}</style>

      <div className="mb-6">
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">
          Payroll Wizard
        </h1>
        <p className="mt-3 text-sm text-slate-400">Process the payroll step by step.</p>
      </div>

      <PayrollTabs />
      <Stepper step={step} />

      {error && (
        <div className="mb-5 flex items-center gap-3 rounded-xl border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-300">
          <AlertCircle size={16} className="shrink-0" />
          {error}
        </div>
      )}

      <div className="rounded-2xl border border-white/10 bg-white/5 p-5">
        {/* ---------------- STEP 1 ---------------- */}
        {step === 1 && (
          <div>
            <h2 className="mb-4 font-semibold text-slate-100">1. Select the payroll month</h2>
            <label htmlFor="wizMonth" className="mb-1.5 block text-xs text-slate-400">
              Payroll month
            </label>
            <input
              id="wizMonth"
              type="month"
              value={month}
              onChange={(e) => setMonth(e.target.value)}
              className="rounded-xl border border-white/10 bg-slate-900/60 px-4 py-2.5 text-sm text-white outline-none focus:border-sky-500"
            />

            <div className="mt-5 text-sm text-slate-300">
              {batchLoading ? (
                <span className="flex items-center gap-2 text-slate-400">
                  <Loader2 size={15} className="animate-spin" /> Checking the batch of {label}...
                </span>
              ) : batch ? (
                <p>
                  Batch of {label}: <b className="text-slate-100">{batch.status}</b>
                </p>
              ) : (
                <p className="flex items-center gap-2 text-slate-400">
                  <Plus size={14} /> There is no batch for {label} yet. It will be created when you continue.
                </p>
              )}
              {monthClosed && (
                <p className="mt-3 rounded-xl border border-orange-500/30 bg-orange-500/10 px-4 py-2 text-orange-200">
                  This month is {status.toLowerCase()}, so it cannot be processed again.
                </p>
              )}
            </div>

            <div className="mt-6 flex justify-end">
              <button
                onClick={goValidate}
                disabled={!month || batchLoading || busy || monthClosed}
                className="flex items-center gap-2 rounded-full bg-green-500 px-6 py-2.5 text-sm font-semibold text-white hover:bg-green-400 disabled:cursor-not-allowed disabled:opacity-50"
              >
                {busy ? <Loader2 size={15} className="animate-spin" /> : null}
                Next: Validate data <ArrowRight size={15} />
              </button>
            </div>
          </div>
        )}

        {/* ---------------- STEP 2 ---------------- */}
        {step === 2 && (
          <div>
            <h2 className="mb-4 font-semibold text-slate-100">2. Validate data for {label}</h2>
            {validating ? (
              <p className="flex items-center gap-2 text-sm text-slate-400">
                <Loader2 size={15} className="animate-spin" /> Checking employees, bank details, PAN and the previous month...
              </p>
            ) : (
              <ul className="space-y-2 text-sm">
                <li className="flex items-center gap-2 text-slate-300">
                  <CheckCircle2 size={16} className="text-green-400" /> {activeCount} active employee(s) found
                </li>
                <li className="flex items-center gap-2 text-slate-300">
                  {errorCount ? (
                    <AlertCircle size={16} className="text-red-400" />
                  ) : (
                    <CheckCircle2 size={16} className="text-green-400" />
                  )}
                  {errorCount ? `${errorCount} error(s) found` : "No data errors found"}
                </li>
                <li className="flex items-center gap-2 text-slate-300">
                  {warningCount ? (
                    <AlertTriangle size={16} className="text-orange-400" />
                  ) : (
                    <CheckCircle2 size={16} className="text-green-400" />
                  )}
                  {warningCount ? `${warningCount} warning(s) found` : "No warnings"}
                </li>
              </ul>
            )}

            <div className="mt-6 flex justify-between">
              <button
                onClick={() => setStep(1)}
                className="flex items-center gap-2 rounded-full bg-white/5 px-5 py-2.5 text-sm text-slate-300 hover:bg-white/10"
              >
                <ArrowLeft size={15} /> Back
              </button>
              <button
                onClick={() => setStep(3)}
                disabled={validating}
                className="flex items-center gap-2 rounded-full bg-green-500 px-6 py-2.5 text-sm font-semibold text-white hover:bg-green-400 disabled:opacity-50"
              >
                Next: Review errors <ArrowRight size={15} />
              </button>
            </div>
          </div>
        )}

        {/* ---------------- STEP 3 ---------------- */}
        {step === 3 && (
          <div>
            <h2 className="mb-4 font-semibold text-slate-100">3. Review errors</h2>
            {issues.length === 0 ? (
              <p className="flex items-center gap-2 rounded-xl border border-green-500/30 bg-green-500/10 px-4 py-3 text-sm text-green-200">
                <CheckCircle2 size={16} /> Nothing to fix. You can continue.
              </p>
            ) : (
              <>
                <ul className="max-h-72 space-y-2 overflow-y-auto text-sm">
                  {issues.map((i, idx) => (
                    <li
                      key={idx}
                      className={`flex items-start gap-2 rounded-xl border px-4 py-2 ${
                        i.level === "error"
                          ? "border-red-500/30 bg-red-500/10 text-red-200"
                          : "border-orange-500/30 bg-orange-500/10 text-orange-200"
                      }`}
                    >
                      {i.level === "error" ? (
                        <AlertCircle size={15} className="mt-0.5 shrink-0" />
                      ) : (
                        <AlertTriangle size={15} className="mt-0.5 shrink-0" />
                      )}
                      {i.text}
                    </li>
                  ))}
                </ul>
                <label className="mt-4 flex items-start gap-2 text-sm text-slate-300">
                  <input
                    type="checkbox"
                    checked={acknowledged}
                    onChange={(e) => setAcknowledged(e.target.checked)}
                    className="mt-1"
                  />
                  I have seen these problems. Employees with errors may be skipped by the payroll run and will appear in the Error Log.
                </label>
              </>
            )}

            <div className="mt-6 flex flex-wrap justify-between gap-3">
              <div className="flex gap-3">
                <button
                  onClick={() => setStep(2)}
                  className="flex items-center gap-2 rounded-full bg-white/5 px-5 py-2.5 text-sm text-slate-300 hover:bg-white/10"
                >
                  <ArrowLeft size={15} /> Back
                </button>
                <button
                  onClick={runValidation}
                  className="rounded-full bg-white/5 px-5 py-2.5 text-sm text-slate-300 hover:bg-white/10"
                >
                  Check again
                </button>
              </div>
              <button
                onClick={() => setStep(4)}
                disabled={issues.length > 0 && !acknowledged}
                className="flex items-center gap-2 rounded-full bg-green-500 px-6 py-2.5 text-sm font-semibold text-white hover:bg-green-400 disabled:cursor-not-allowed disabled:opacity-50"
              >
                Next: Confirm <ArrowRight size={15} />
              </button>
            </div>
          </div>
        )}

        {/* ---------------- STEP 4 ---------------- */}
        {step === 4 && (
          <div>
            <h2 className="mb-4 font-semibold text-slate-100">4. Confirm and process</h2>

            {!result && (
              <>
                <dl className="mb-5 grid max-w-md grid-cols-2 gap-y-2 text-sm">
                  <dt className="text-slate-400">Month</dt>
                  <dd className="text-slate-100">{label}</dd>
                  <dt className="text-slate-400">Active employees</dt>
                  <dd className="text-slate-100">{activeCount}</dd>
                  <dt className="text-slate-400">Errors / warnings</dt>
                  <dd className="text-slate-100">
                    {errorCount} / {warningCount}
                  </dd>
                </dl>

                <button
                  onClick={confirmProcess}
                  disabled={processing || monthClosed}
                  className="flex items-center gap-2 rounded-full bg-green-500 px-6 py-2.5 text-sm font-semibold text-white hover:bg-green-400 disabled:cursor-not-allowed disabled:opacity-50"
                >
                  {processing ? <Loader2 size={16} className="animate-spin" /> : <Play size={16} />}
                  {processing ? "Processing..." : `Confirm - process payroll for ${label}`}
                </button>

                {processing && (
                  <div className="mt-5">
                    <p className="mb-2 text-sm text-slate-300">
                      Processing payroll for {label}
                      {percent !== null && ` - ${progress.processed} of ${progress.total} employees (${percent}%)`}. Please keep this page open...
                    </p>
                    <div className="relative h-2 w-full overflow-hidden rounded-full bg-white/10">
                      {percent !== null ? (
                        <div className="h-2 rounded-full bg-green-400 transition-all duration-500" style={{ width: `${percent}%` }} />
                      ) : (
                        <div
                          className="absolute inset-y-0 left-0 w-1/3 rounded-full bg-green-400"
                          style={{ animation: "wizSlide 1.4s ease-in-out infinite" }}
                        />
                      )}
                    </div>
                  </div>
                )}

                {!processing && (
                  <div className="mt-6">
                    <button
                      onClick={() => setStep(3)}
                      className="flex items-center gap-2 rounded-full bg-white/5 px-5 py-2.5 text-sm text-slate-300 hover:bg-white/10"
                    >
                      <ArrowLeft size={15} /> Back
                    </button>
                  </div>
                )}
              </>
            )}

            {result && (
              <div>
                <div className="mb-4 flex items-center gap-3 rounded-2xl border border-green-500/30 bg-green-500/10 p-4">
                  <CheckCircle2 size={22} className="text-green-300" />
                  <div>
                    <p className="font-semibold text-green-200">Payroll for {monthLabel(result.month)} is processed</p>
                    <p className="text-sm text-green-300/80">
                      {result.totalProcessed} processed, {result.errors.length} failed
                    </p>
                  </div>
                </div>

                <div className="mb-4 grid grid-cols-2 gap-3 lg:grid-cols-4">
                  <div className="rounded-xl border border-white/10 p-3">
                    <p className="text-xs text-slate-400">Total Gross</p>
                    <p className="font-semibold text-slate-100">{formatMoney(result.totalGross)}</p>
                  </div>
                  <div className="rounded-xl border border-white/10 p-3">
                    <p className="text-xs text-slate-400">Total Deductions</p>
                    <p className="font-semibold text-red-300">{fullView ? formatMoney(result.totalDeductions) : MASK}</p>
                  </div>
                  <div className="rounded-xl border border-white/10 p-3">
                    <p className="text-xs text-slate-400">Total Net Pay</p>
                    <p className="font-semibold text-green-300">{fullView ? formatMoney(result.totalNet) : MASK}</p>
                  </div>
                  <div className="rounded-xl border border-white/10 p-3">
                    <p className="text-xs text-slate-400">Failed</p>
                    <p className="font-semibold text-orange-300">{result.errors.length}</p>
                  </div>
                </div>

                {result.errors.length > 0 && (
                  <ul className="mb-4 max-h-48 space-y-1 overflow-y-auto text-sm text-orange-200">
                    {result.errors.map((e) => (
                      <li key={e.key}>
                        {e.employeeName}: {e.reason}
                      </li>
                    ))}
                  </ul>
                )}

                <div className="flex flex-wrap gap-3">
                  <Link href="/payroll" className="rounded-full bg-sky-500 px-5 py-2.5 text-sm font-semibold text-white hover:bg-sky-400">
                    Go to Processing (approve / lock)
                  </Link>
                  {result.errors.length > 0 && (
                    <Link href="/payroll/errors" className="rounded-full bg-white/5 px-5 py-2.5 text-sm text-slate-200 hover:bg-white/10">
                      View the error log
                    </Link>
                  )}
                  <button onClick={restart} className="rounded-full bg-white/5 px-5 py-2.5 text-sm text-slate-300 hover:bg-white/10">
                    Start again
                  </button>
                </div>
              </div>
            )}
          </div>
        )}
      </div>
    </MainLayout>
  );
}
