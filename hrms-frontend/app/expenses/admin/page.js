"use client";

// S-5.3  Expense claims review (HR Admin / Finance Admin / Super Admin)
//  - Reject needs a comment (button stays disabled until a comment is typed; backend also returns 400)
//  - Receipt is downloaded with the login token (fetchBlobUrl) and shown in a modal. No public link.
import { useCallback, useEffect, useState } from "react";
import { Eye, Check, X } from "lucide-react";
import MainLayout from "../../components/MainLayout";
import Alert from "../../components/common/Alert";
import { fetchBlobUrl } from "@/services/api";
import { ENDPOINTS } from "@/services/endpoints";
import { getExpensesToReview, approveExpense, rejectExpense } from "@/services/workflowService";
import { useSession } from "@/services/features/utils/useSession";

const ROLES = ["HR_ADMIN", "FINANCE_ADMIN", "SUPER_ADMIN"];
// Who may act on which step (the backend enforces this too):
//  PENDING          -> first approval by HR Admin / Super Admin (manager also, on the manager page)
//  MANAGER_APPROVED -> finance approval by Finance Admin / Super Admin
// Nobody may approve or reject their own claim (backend: 403 SELF_APPROVAL_FORBIDDEN).
const STEP_ROLES = { PENDING: ["HR_ADMIN", "SUPER_ADMIN"], MANAGER_APPROVED: ["FINANCE_ADMIN", "SUPER_ADMIN"] };
const STEP_LABEL = { PENDING: "Pending", MANAGER_APPROVED: "Manager approved" };

export default function ExpenseAdminPage() {
  const { role, ready, employeeId } = useSession();
  const [rows, setRows] = useState([]);
  const [comments, setComments] = useState({});
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busyId, setBusyId] = useState(null);
  const [receipt, setReceipt] = useState(null); // { url, type }

  const load = useCallback(async () => {
    try {
      setRows(await getExpensesToReview());
      setError("");
    } catch (e) {
      setError(e.message);
    }
  }, []);

  useEffect(() => {
    queueMicrotask(load);
  }, [load]);

  const decide = async (row, approve) => {
    const comment = (comments[row.id] || "").trim();
    if (!approve && !comment) {
      setError("A comment is required to reject a claim.");
      return;
    }
    setBusyId(row.id);
    setError("");
    try {
      if (approve) await approveExpense(row.id, comment);
      else await rejectExpense(row.id, comment);
      setNotice(`Claim #${row.id} ${approve ? "approved" : "rejected"}.`);
      await load();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusyId(null);
    }
  };

  const openReceipt = async (row) => {
    try {
      const url = await fetchBlobUrl(ENDPOINTS.expenseReceipt(row.id));
      const isPdf = /\.pdf$/i.test(row.receiptUrl || "");
      setReceipt({ url, isPdf });
    } catch (e) {
      setError(e.message);
    }
  };

  const closeReceipt = () => {
    if (receipt) URL.revokeObjectURL(receipt.url); // free the temporary file
    setReceipt(null);
  };

  if (ready && !ROLES.includes(role)) {
    return (
      <MainLayout>
        <Alert type="warning" message="Only HR Admin, Finance Admin and Super Admin can review expense claims." />
      </MainLayout>
    );
  }

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">Expense claims</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">Pending claims waiting for review. Rejecting needs a comment.</p>

      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}
      {notice && <Alert type="success" message={notice} onClose={() => setNotice("")} className="mb-4" />}

      <div className="overflow-x-auto rounded-2xl border border-white/10">
        <table className="w-full min-w-[900px] text-left text-sm">
          <thead className="bg-white/5 text-xs uppercase text-slate-400">
            <tr>
              {["Employee", "Title / category", "Amount", "Date", "Receipt", "Comment", "Decision"].map((h) => (
                <th key={h} className="px-4 py-3">{h}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => {
              const hasComment = (comments[r.id] || "").trim().length > 0;
              const st = String(r.status || "PENDING").toUpperCase();
              const mine = employeeId && Number(r.employeeId) === Number(employeeId);
              const roleCanAct = (STEP_ROLES[st] || []).includes(role);
              const note = mine
                ? "You cannot approve your own claim."
                : !roleCanAct
                ? st === "MANAGER_APPROVED" ? "Waiting for Finance." : "Waiting for HR or the manager."
                : "";
              return (
                <tr key={r.id} className="border-t border-white/10">
                  <td className="px-4 py-3 text-slate-200">{r.employeeName || `Employee #${r.employeeId}`}</td>
                  <td className="px-4 py-3 text-slate-300">
                    {r.title || "-"}
                    <span className="block text-xs text-slate-500">{r.category} · {STEP_LABEL[st] || st}</span>
                  </td>
                  <td className="px-4 py-3 text-slate-200">
                    {r.currency || "INR"} {Number(r.amount || 0).toLocaleString("en-IN")}
                  </td>
                  <td className="px-4 py-3 text-slate-300">{r.claimDate || "-"}</td>
                  <td className="px-4 py-3">
                    {r.receiptUrl ? (
                      <button
                        type="button"
                        onClick={() => openReceipt(r)}
                        className="inline-flex items-center gap-1 text-sky-300 hover:underline"
                      >
                        <Eye size={14} /> View
                      </button>
                    ) : (
                      <span className="text-slate-500">No receipt</span>
                    )}
                  </td>
                  <td className="px-4 py-3">
                    <input
                      value={comments[r.id] || ""}
                      onChange={(e) => setComments((c) => ({ ...c, [r.id]: e.target.value }))}
                      placeholder="Required to reject"
                      aria-label={`Comment for claim ${r.id}`}
                      className="w-48 rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm text-slate-100"
                    />
                  </td>
                  <td className="px-4 py-3">
                    {note && <p className="text-xs text-slate-400">{note}</p>}
                    <div className={`flex gap-2 whitespace-nowrap ${note ? "hidden" : ""}`}>
                      <button
                        type="button"
                        disabled={busyId === r.id}
                        onClick={() => decide(r, true)}
                        className="inline-flex items-center gap-1 rounded-full bg-green-600 px-3 py-1.5 text-xs font-semibold text-white disabled:opacity-40"
                      >
                        <Check size={13} /> Approve
                      </button>
                      <button
                        type="button"
                        disabled={busyId === r.id || !hasComment}
                        onClick={() => decide(r, false)}
                        title={hasComment ? "" : "Type a comment first"}
                        className="inline-flex items-center gap-1 rounded-full bg-red-600 px-3 py-1.5 text-xs font-semibold text-white disabled:opacity-40"
                      >
                        <X size={13} /> Reject
                      </button>
                    </div>
                  </td>
                </tr>
              );
            })}
            {rows.length === 0 && (
              <tr>
                <td colSpan={7} className="px-4 py-10 text-center text-slate-400">No expense claims waiting for review.</td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      {receipt && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Receipt preview"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4"
          onClick={closeReceipt}
        >
          <div className="max-h-[90vh] w-full max-w-3xl overflow-auto rounded-2xl bg-slate-950 p-3" onClick={(e) => e.stopPropagation()}>
            <div className="mb-2 flex justify-end">
              <button type="button" onClick={closeReceipt} className="rounded-full bg-white/10 px-4 py-1.5 text-sm text-white">
                Close
              </button>
            </div>
            {receipt.isPdf ? (
              <iframe src={receipt.url} title="Receipt" className="h-[75vh] w-full rounded-lg bg-white" />
            ) : (
              // eslint-disable-next-line @next/next/no-img-element
              <img src={receipt.url} alt="Expense receipt" className="mx-auto max-h-[75vh] object-contain" />
            )}
          </div>
        </div>
      )}
    </MainLayout>
  );
}
