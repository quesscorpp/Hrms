"use client";

import { useCallback, useEffect, useState } from "react";
import Alert from "./Alert.jsx";
import SecureDocumentPreview from "./SecureDocumentPreview.jsx";
import { ListSkeleton } from "../Skeleton.js";
import PayslipTrendChart from "./PayslipTrendChart.jsx";
import { useToast } from "./ToastProvider.jsx";
import {
  getPayslips,
  getPayslipPdfUrl,
  normalizePayslips,
} from "../../../services/features/payslipService.js";
import { callApi } from "../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../services/features/utils/getErrorMessage.js";
import { formatMoney } from "../../../services/features/utils/salaryHelpers.js";
import { formatPeriod } from "../../../services/features/utils/payrollDraftHelpers.js";

const isMissing = (message) => /no static resource|not found|404/i.test(String(message));

// T-18  Employee self-service: list of past payslips, newest first.
//   "View" opens the PDF in a modal (T-19), "Download PDF" saves the file.
export default function EmployeePayslipHistory({ employeeId }) {
  const [payslips, setPayslips] = useState([]);
  //const [loading, setLoading] = useState(true);
  const [loading, setLoading] = useState(Boolean(employeeId));
  const [error, setError] = useState("");
  const [notReady, setNotReady] = useState(false);
  const [busyId, setBusyId] = useState(null);
  const [viewer, setViewer] = useState(null); // { id, title, fileName }  (T-25: the file is loaded by SecureDocumentPreview)
  const toast = useToast();

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    setNotReady(false);
    const result = await callApi(() => getPayslips(employeeId));
    if (result.ok) {
      setPayslips(normalizePayslips(result.data));
    } else {
      const message = getErrorMessage(result);
      setPayslips([]);
      if (isMissing(message)) setNotReady(true);
      else setError(message);
    }
    setLoading(false);
  }, [employeeId]);

  // useEffect(() => {
  //   if (employeeId) load();
  //   else setLoading(false);
  // }, [employeeId, load]);
  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
    if (employeeId) {
      load();
    }
    });
  }, [employeeId, load]);

  const closeViewer = useCallback(() => setViewer(null), []);

  const fileNameOf = (p) => `payslip-${p.month || p.id}.pdf`;

  const openPdf = (p) =>
    setViewer({ id: p.id, title: `Payslip - ${formatPeriod(p.month)}`, fileName: fileNameOf(p) });

  const download = async (p) => {
    setBusyId(`dl-${p.id}`);
    setError("");
    try {
      const url = await getPayslipPdfUrl(p.id);
      const a = document.createElement("a");
      a.href = url;
      a.download = fileNameOf(p);
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10000);
      toast.success("Payslip downloaded");
    } catch (e) {
      setError(e.message || "Could not download the payslip.");
      toast.error(e.message || "Could not download the payslip.");
    }
    setBusyId(null);
  };

  if (!employeeId) {
    return (
      <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-6 text-center text-sm text-slate-400">
        Your login is not linked to an employee record, so there are no payslips to show.
      </p>
    );
  }

  return (
    <div>
      <Alert type="error" message={error} />
      {notReady && (
        <Alert
          type="warning"
          message="Payslips are not available yet: the backend payslip API (GET /api/v1/payslips) is not ready."
        />
      )}

      {!loading && <PayslipTrendChart payslips={payslips} />}

      {/* T-26 phones: one card per payslip (the wide table is only for tablets and computers) */}
      <div className="space-y-3 md:hidden">
        {loading && <ListSkeleton rows={3} label="Loading payslips" />}
        {!loading && payslips.length === 0 && (
          <div className="rounded-xl border border-white/10 px-4 py-10 text-center">
            <p className="text-3xl">🧾</p>
            <p className="mt-2 font-semibold text-slate-300">No payslips yet</p>
            <p className="text-sm text-slate-400">Your payslips appear here after payroll is processed.</p>
          </div>
        )}
        {!loading &&
          payslips.map((p) => (
            <div key={p.id} className="rounded-xl border border-white/10 bg-white/5 p-4">
              <div className="mb-3 flex items-center justify-between">
                <p className="font-semibold text-slate-100">{formatPeriod(p.month) || "—"}</p>
                <p className="text-lg font-bold text-sky-300">{formatMoney(p.net)}</p>
              </div>
              <dl className="mb-3 grid grid-cols-2 gap-2 text-xs">
                <div><dt className="text-slate-400">Gross</dt><dd className="text-slate-200">{formatMoney(p.gross)}</dd></div>
                <div><dt className="text-slate-400">Deductions</dt><dd className="text-slate-200">{formatMoney(p.deductions)}</dd></div>
              </dl>
              <div className="grid grid-cols-2 gap-2">
                <button onClick={() => openPdf(p)} aria-label={`View payslip ${formatPeriod(p.month)}`} className="rounded-lg bg-slate-800 py-2.5 text-sm font-medium text-slate-200 hover:bg-white/10">View</button>
                <button onClick={() => download(p)} disabled={busyId !== null} aria-label={`Download payslip ${formatPeriod(p.month)}`} className="rounded-lg bg-sky-500 py-2.5 text-sm font-medium text-white hover:bg-sky-600 disabled:opacity-50">
                  {busyId === `dl-${p.id}` ? "Preparing..." : "Download"}
                </button>
              </div>
            </div>
          ))}
      </div>

      <div className="hidden overflow-x-auto rounded-lg border border-white/10 md:block">
        <table className="min-w-full text-left text-sm">
          <caption className="sr-only">Past payslips</caption>
          <thead className="bg-[#0f1a2e] text-xs uppercase text-slate-400">
            <tr>
              <th scope="col" className="px-4 py-3">Month</th>
              <th className="px-4 py-3 text-right">Gross</th>
              <th className="px-4 py-3 text-right">Deductions</th>
              <th className="px-4 py-3 text-right">Net Pay</th>
              <th className="px-4 py-3 text-right">Payslip</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-white/10">
            {loading && (
              <tr>
                <td colSpan={5} className="px-4 py-6"><ListSkeleton rows={3} label="Loading payslips" /></td>
              </tr>
            )}
            {!loading && payslips.length === 0 && (
              <tr>
                <td colSpan={5} className="px-4 py-12 text-center">
                  <p className="text-3xl">🧾</p>
                  <p className="mt-2 font-semibold text-slate-300">No payslips yet</p>
                  <p className="text-sm text-slate-400">Your payslips appear here after payroll is processed.</p>
                </td>
              </tr>
            )}
            {!loading &&
              payslips.map((p) => (
                <tr key={p.id} className="hover:bg-white/5">
                  <td className="whitespace-nowrap px-4 py-3 font-medium text-slate-100">
                    {formatPeriod(p.month) || "—"}
                  </td>
                  <td className="whitespace-nowrap px-4 py-3 text-right text-slate-300">{formatMoney(p.gross)}</td>
                  <td className="whitespace-nowrap px-4 py-3 text-right text-slate-300">{formatMoney(p.deductions)}</td>
                  <td className="whitespace-nowrap px-4 py-3 text-right font-semibold text-sky-300">{formatMoney(p.net)}</td>
                  <td className="whitespace-nowrap px-4 py-3 text-right">
                    <button
                      onClick={() => openPdf(p)}
                      disabled={busyId !== null}
                      className="mr-2 rounded-lg bg-slate-800 px-3 py-1.5 text-xs font-medium text-slate-300 hover:bg-white/10 disabled:opacity-50"
                    >
                      {busyId === `view-${p.id}` ? "Opening..." : "View"}
                    </button>
                    <button
                      onClick={() => download(p)}
                      disabled={busyId !== null}
                      className="rounded-lg bg-sky-500 px-3 py-1.5 text-xs font-medium text-white hover:bg-sky-600 disabled:opacity-50"
                    >
                      {busyId === `dl-${p.id}` ? "Preparing..." : "Download PDF"}
                    </button>
                  </td>
                </tr>
              ))}
          </tbody>
        </table>
      </div>

      {viewer && (
        <SecureDocumentPreview
          load={() => getPayslipPdfUrl(viewer.id)}
          title={viewer.title}
          fileName={viewer.fileName}
          onClose={closeViewer}
        />
      )}
    </div>
  );
}
