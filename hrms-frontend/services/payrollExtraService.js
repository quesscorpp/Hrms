// S-17 .. S-20  Payroll: processing summary, statutory config, professional tax slabs, error log.
// All URLs live in services/endpoints.js. If Naresh/Varma change a URL, change it THERE only.
import { request } from "./api";
import { ENDPOINTS } from "./endpoints";
import { normalizeRecord } from "./payrollService";

const num = (v) => (v === null || v === undefined || v === "" ? 0 : Number(v));
const dateOnly = (v) => (v ? String(v).slice(0, 10) : "");
const list = (d, ...keys) => {
  if (Array.isArray(d)) return d;
  for (const k of keys) if (Array.isArray(d?.[k])) return d[k];
  return [];
};

// true when the backend has not built this API yet (so the page can say so clearly)
export const isMissingApi = (err) =>
  /no static resource|not found|\(404\)|\b404\b/i.test(String(err?.message || ""));

// ---------- S-17 / S-20 : processing ----------

const normalizeError = (e, i) => {
  const id = e.employeeId ?? e.employee?.id ?? e.id ?? i;
  return {
    key: `${id}-${i}`,
    employeeId: id,
    employeeName: e.employeeName || e.employee?.fullName || e.name || `Employee ${id}`,
    reason: e.reason || e.message || e.error || "Unknown error",
  };
};
export const normalizeErrors = (d) =>
  list(d, "errors", "failures", "failedEmployees", "content").map(normalizeError);

// POST /api/v1/payroll/process/{month}
//   -> { message, totalEmployeesProcessed, records:[...], errors:[{employeeId, employeeName, reason}],
//        totalGross?, totalDeductions?, totalNet? }
export const processPayrollFull = async (month) => {
  const data = await request(ENDPOINTS.payrollProcess(month), { method: "POST" });
  const records = list(data, "records").map(normalizeRecord);
  const sum = (f) => records.reduce((t, r) => t + (r[f] || 0), 0);
  return {
    message: data?.message || "",
    totalProcessed: data?.totalEmployeesProcessed ?? records.length,
    totalGross: data?.totalGross ?? data?.totalGrossSalary ?? sum("gross"),
    totalDeductions: data?.totalDeductions ?? sum("deductions"),
    totalNet: data?.totalNet ?? data?.totalNetSalary ?? sum("net"),
    errors: normalizeErrors(data),
    records,
  };
};

// ---------- S-4.1 async payroll (Naresh N-4.2) ----------
// POST /api/v1/payroll/process-async/{month}  -> 202 { jobId, payrollMonth, status:"QUEUED", statusUrl }
// GET  /api/v1/payroll/jobs/{jobId}           -> { status: QUEUED | PROCESSING | COMPLETED | FAILED | DLQ,
//                                                  totalEmployees, processedEmployees, failedEmployees, errorMessage,
//                                                  attemptCount, maxAttempts }
// FAILED = the worker will retry; DLQ = it failed 3 times and was moved to the dead-letter queue.
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

export const getPayrollJob = async (jobId) => {
  const d = await request(ENDPOINTS.payrollJob(jobId));
  const total = num(d?.totalEmployees);
  const processed = num(d?.processedEmployees);
  return {
    status: String(d?.status || "").toUpperCase(),
    total,
    processed,
    failed: num(d?.failedEmployees),
    errorMessage: d?.errorMessage || "",
    attempt: num(d?.attemptCount),
    maxAttempts: num(d?.maxAttempts) || 3,
    percent: total > 0 ? Math.min(100, Math.round((processed / total) * 100)) : null,
  };
};

// Start the job, wait for it (polling every 2 s, at most 10 minutes) and return the SAME shape as processPayrollFull,
// so the pages need no other change.  onProgress({ percent, processed, total }) is called after every poll.
export const processPayrollAsync = async (month, onProgress) => {
  const accepted = await request(ENDPOINTS.payrollProcessAsync(month), { method: "POST" });
  const jobId = accepted?.jobId;
  if (!jobId) throw new Error("The server did not return a payroll job id.");

  let finished = false;
  let failedPolls = 0;
  let lastError = "";
  for (let i = 0; i < 300 && !finished; i += 1) {
    const job = await getPayrollJob(jobId);
    if (job.errorMessage) lastError = job.errorMessage;
    // FAILED = the worker may retry, but if it stays FAILED (or all attempts are used) stop the spinner and show the reason
    failedPolls = job.status === "FAILED" ? failedPolls + 1 : 0;
    if (job.status === "FAILED" && (job.attempt >= job.maxAttempts || failedPolls >= 5)) {
      throw new Error(`Payroll failed: ${lastError || "the server could not process this month"}. Tell the backend team (job ${jobId}).`);
    }
    if (onProgress) onProgress({ percent: job.percent, processed: job.processed, total: job.total, status: job.status });
    if (job.status === "COMPLETED") finished = true;
    else if (job.status === "DLQ") {
      throw new Error(job.errorMessage || `The payroll job failed ${job.maxAttempts} times. Ask the backend team to check the dead-letter queue.`);
    } else await sleep(2000);
  }
  if (!finished) throw new Error(lastError ? `Payroll did not finish: ${lastError}` : "Payroll is still running. Open the Payroll page again in a few minutes to see the result.");

  const draft = await request(ENDPOINTS.payrollDraftMonth(month));
  const records = list(draft, "records", "content").map(normalizeRecord);
  let errors = [];
  try {
    errors = await getProcessErrors(month);
  } catch {
    /* the error list is optional */
  }
  const sum = (f) => records.reduce((t, r) => t + (r[f] || 0), 0);
  return {
    message: "Payroll processed",
    totalProcessed: records.length,
    totalGross: sum("gross"),
    totalDeductions: sum("deductions"),
    totalNet: sum("net"),
    errors,
    records,
  };
};

// GET /api/v1/payroll/process/{month}/status  -> { status, total, processed, failed }
// OPTIONAL: if the backend has no such API the progress bar just keeps moving.
export const getProcessStatus = async (month) => {
  const d = await request(ENDPOINTS.payrollProcessStatus(month));
  const total = num(d?.total ?? d?.totalEmployees);
  const processed = num(d?.processed ?? d?.processedCount);
  return {
    status: String(d?.status || "").toUpperCase(),
    total,
    processed,
    percent: total > 0 ? Math.min(100, Math.round((processed / total) * 100)) : null,
  };
};

// GET /api/v1/payroll/process/{month}/errors  -> [{ employeeId, employeeName, reason }]
export const getProcessErrors = async (month) =>
  normalizeErrors(await request(ENDPOINTS.payrollProcessErrors(month)));

// ---------- S-18 Statutory configuration ----------

export const DEFAULT_STATUTORY = { pfPercent: 12, esiPercent: 1.75, esiGrossThreshold: 21000 };

const normalizeStatutory = (d) => ({
  effectiveFrom: dateOnly(d?.effectiveFrom ?? d?.effectiveDate ?? d?.validFrom),
  pfPercent: num(d?.pfPercent ?? d?.pfRate ?? DEFAULT_STATUTORY.pfPercent),
  esiPercent: num(d?.esiPercent ?? d?.esiRate ?? DEFAULT_STATUTORY.esiPercent),
  esiGrossThreshold: num(
    d?.esiGrossThreshold ?? d?.esiThreshold ?? DEFAULT_STATUTORY.esiGrossThreshold
  ),
});

// GET /api/v1/payroll/statutory-config -> { pfPercent, esiPercent, esiGrossThreshold }
export const getStatutoryConfig = async () =>
  normalizeStatutory(await request(ENDPOINTS.statutoryConfig));

// PUT /api/v1/payroll/statutory-config   body = the same 3 fields
export const saveStatutoryConfig = async (cfg) =>
  normalizeStatutory(
    await request(ENDPOINTS.statutoryConfig, {
      method: "PUT",
      body: JSON.stringify({
        pfPercent: Number(cfg.pfPercent),
        esiPercent: Number(cfg.esiPercent),
        esiGrossThreshold: Number(cfg.esiGrossThreshold),
        ...(cfg.effectiveFrom ? { effectiveFrom: cfg.effectiveFrom } : {}),
      }),
    })
  );

// ---------- S-19 Professional Tax slabs ----------

const normalizeSlab = (s) => ({
  id: s.id,
  effectiveFrom: dateOnly(s.effectiveFrom ?? s.effectiveDate ?? s.validFrom),
  effectiveTo: dateOnly(s.effectiveTo ?? s.validTo),
  state: s.state || "",
  minSalary: num(s.minSalary ?? s.fromAmount),
  maxSalary:
    s.maxSalary === null || s.maxSalary === undefined || s.maxSalary === ""
      ? null
      : num(s.maxSalary ?? s.toAmount),
  monthlyTax: num(s.monthlyTax ?? s.taxAmount ?? s.tax),
});

// GET /api/v1/payroll/professional-tax-slabs  (optional ?state=Karnataka)
export const getPtSlabs = async () =>
  list(await request(ENDPOINTS.ptSlabs), "slabs", "content").map(normalizeSlab);

const slabBody = (s) =>
  JSON.stringify({
    ...(s.effectiveFrom ? { effectiveFrom: s.effectiveFrom } : {}),
    ...(s.effectiveTo ? { effectiveTo: s.effectiveTo } : {}),
    state: s.state.trim(),
    minSalary: Number(s.minSalary),
    maxSalary: s.maxSalary === "" || s.maxSalary === null ? null : Number(s.maxSalary),
    monthlyTax: Number(s.monthlyTax),
  });

// POST /api/v1/payroll/professional-tax-slabs
export const createPtSlab = async (s) =>
  normalizeSlab(await request(ENDPOINTS.ptSlabs, { method: "POST", body: slabBody(s) }));

// PUT /api/v1/payroll/professional-tax-slabs/{id}
export const updatePtSlab = async (id, s) =>
  normalizeSlab(await request(ENDPOINTS.ptSlab(id), { method: "PUT", body: slabBody(s) }));

// DELETE /api/v1/payroll/professional-tax-slabs/{id}
export const deletePtSlab = (id) => request(ENDPOINTS.ptSlab(id), { method: "DELETE" });
