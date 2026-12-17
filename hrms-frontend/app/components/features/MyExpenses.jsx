"use client";

// T-5.1  My Expenses (employee self-service): my claims + a form to submit a new claim.
// Receipt: "Take photo" opens the phone camera (capture="environment"), "Choose file" opens gallery / files.
// Photos are shrunk in the browser to fit the 5 MB backend limit. Receipts are viewed through a blob: URL (no storage path).
import { useCallback, useEffect, useRef, useState } from "react";
import { Camera, Paperclip } from "lucide-react";
import Alert from "./Alert.jsx";
import { ListSkeleton } from "../Skeleton.js";
import SelfieCapture from "../SelfieCapture.js";
import useDialogA11y from "../common/useDialogA11y.js";
import { useToast } from "./ToastProvider.jsx";
import {
  EXPENSE_CATEGORIES, MAX_RECEIPT_BYTES, RECEIPT_TYPES,
  getMyExpenses, submitExpense, uploadExpenseReceipt, getReceiptBlobUrl,
} from "../../../services/essWorkflowService.js";
import { prepareReceipt } from "../../../services/features/utils/imageCompress.js";
import { formatDate } from "../../../services/api.js";
import { formatMoney } from "../../../services/features/utils/salaryHelpers.js";

const STATUS_STYLE = {
  PENDING: "bg-yellow-500/15 text-yellow-300",
  MANAGER_APPROVED: "bg-sky-500/15 text-sky-300",
  FINANCE_APPROVED: "bg-sky-500/15 text-sky-300",
  PAID: "bg-green-500/15 text-green-300",
  REJECTED: "bg-red-500/15 text-red-300",
};
const label = (s) => String(s || "").replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase());
// local date (toISOString() is UTC: in India it gives YESTERDAY until 05:30 in the morning)
const today = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
const field = "w-full rounded-lg border border-white/15 bg-transparent px-3 py-2 text-sm text-slate-100 outline-none focus:ring-2 focus:ring-sky-500";
const EMPTY = { title: "", category: "TRAVEL", amount: "", expenseDate: today(), description: "" };

function ReceiptModal({ receipt, onClose }) {
  const ref = useDialogA11y(onClose);
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-3" onClick={onClose}>
      <div role="dialog" aria-modal="true" aria-label="Receipt" ref={ref} tabIndex={-1} onClick={(e) => e.stopPropagation()} onContextMenu={(e) => e.preventDefault()}
        className="flex max-h-[92vh] w-full max-w-2xl flex-col rounded-2xl bg-[#111833] shadow-xl">
        <div className="flex items-center justify-between border-b border-white/10 px-5 py-3">
          <h3 className="font-semibold text-slate-100">Receipt</h3>
          <button type="button" onClick={onClose} className="rounded-lg bg-slate-800 px-3 py-1.5 text-sm text-slate-300">Close</button>
        </div>
        <div className="flex-1 overflow-auto p-3">
          {receipt.isPdf
            ? <iframe title="Receipt PDF" src={receipt.url} className="h-[70vh] w-full rounded-lg bg-white" />
            // eslint-disable-next-line @next/next/no-img-element
            : <img src={receipt.url} alt="Uploaded receipt" className="mx-auto max-h-[75vh] max-w-full rounded-lg object-contain" />}
        </div>
      </div>
    </div>
  );
}

export default function MyExpenses({ employeeId }) {
  const [claims, setClaims] = useState([]);
  const [loading, setLoading] = useState(Boolean(employeeId));
  const [error, setError] = useState("");
  const [form, setForm] = useState(EMPTY);
  const [file, setFile] = useState(null);
  const [preview, setPreview] = useState("");
  const [fieldErrors, setFieldErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const [receipt, setReceipt] = useState(null);
  const [attachFor, setAttachFor] = useState(null); // claim id that gets a receipt later
  const [showCam, setShowCam] = useState(false); // live camera dialog for "Take photo"
  const gallery = useRef(null);
  const later = useRef(null);
  const toast = useToast();

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const list = await getMyExpenses(employeeId);
      setClaims([...list].sort((a, b) => String(b.createdAt || b.expenseDate).localeCompare(String(a.createdAt || a.expenseDate))));
      setError("");
    } catch (e) {
      setError(e.message || "Could not load your claims.");
    }
    setLoading(false);
  }, [employeeId]);

  useEffect(() => {
    if (employeeId) queueMicrotask(load);
  }, [employeeId, load]);

  // preview thumbnail (revoked when replaced / unmounted)
  useEffect(() => {
    if (!file || !file.type.startsWith("image/")) {
      queueMicrotask(() => setPreview(""));
      return;
    }
    const url = URL.createObjectURL(file);
    queueMicrotask(() => setPreview(url));
    return () => URL.revokeObjectURL(url);
  }, [file]);

  const checkFile = (f) => {
    if (!RECEIPT_TYPES.includes(f.type)) return "Receipt must be a PDF, JPEG, PNG or WEBP file.";
    if (f.size > MAX_RECEIPT_BYTES) return "Receipt is larger than 5 MB even after shrinking. Please choose a smaller file.";
    return "";
  };

  const accept = async (raw) => {
    const f = await prepareReceipt(raw);
    const problem = checkFile(f);
    setFieldErrors((x) => ({ ...x, receipt: problem }));
    setFile(problem ? null : f);
  };

  const pick = async (e) => {
    const raw = e.target.files?.[0];
    e.target.value = ""; // the same photo can be picked again
    if (raw) await accept(raw);
  };

  // photo from the live camera dialog
  const onCamera = async (photo) => {
    setShowCam(false);
    await accept(photo);
  };

  const validate = () => {
    const err = {};
    if (!form.title.trim()) err.title = "Enter what the expense was for.";
    const amt = Number(form.amount);
    if (!form.amount || !(amt > 0)) err.amount = "Enter an amount greater than 0.";
    if (!form.expenseDate) err.expenseDate = "Choose the expense date.";
    else if (form.expenseDate > today()) err.expenseDate = "The expense date cannot be in the future.";
    if (!file) err.receipt = "Attach a receipt (photo or PDF).";
    setFieldErrors(err);
    return Object.keys(err).length === 0;
  };

  const submit = async (e) => {
    e.preventDefault();
    if (busy || !validate()) return;
    setBusy(true);
    setError("");
    let created;
    try {
      created = await submitExpense({
        employeeId: Number(employeeId),
        title: form.title.trim(),
        category: form.category,
        amount: Number(form.amount),
        expenseDate: form.expenseDate,
        description: form.description.trim() || null,
        currency: "INR",
      });
    } catch (err) {
      setError(err.message || "Could not submit the claim.");
      setBusy(false);
      return;
    }
    try {
      await uploadExpenseReceipt(created.id, file);
      toast.success("Expense claim submitted");
    } catch (err) {
      toast.warning("Claim saved, but the receipt did not upload. Use 'Attach receipt' on the claim to retry.");
      setError(err.message || "Receipt upload failed.");
    }
    setForm(EMPTY);
    setFile(null);
    setFieldErrors({});
    setBusy(false);
    load();
  };

  const attachLater = async (e) => {
    const raw = e.target.files?.[0];
    e.target.value = "";
    const id = attachFor;
    setAttachFor(null);
    if (!raw || !id) return;
    const f = await prepareReceipt(raw);
    const problem = checkFile(f);
    if (problem) return setError(problem);
    try {
      await uploadExpenseReceipt(id, f);
      toast.success("Receipt attached");
      load();
    } catch (err) {
      setError(err.message || "Receipt upload failed.");
    }
  };

  const openReceipt = async (c) => {
    try {
      const url = await getReceiptBlobUrl(c.id);
      setReceipt({ url, isPdf: /\.pdf(\?|$)/i.test(c.receiptUrl || "") });
    } catch (err) {
      setError(err.message || "Could not open the receipt.");
    }
  };
  const closeReceipt = () => {
    if (receipt) URL.revokeObjectURL(receipt.url);
    setReceipt(null);
  };

  if (!employeeId) {
    return <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-6 text-center text-sm text-slate-400">Your login is not linked to an employee record, so claims cannot be submitted.</p>;
  }

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const errText = (k) => fieldErrors[k] && <p id={`err-${k}`} role="alert" className="mt-1 text-xs text-red-300">{fieldErrors[k]}</p>;
  const ariaFor = (k) => ({ "aria-invalid": fieldErrors[k] ? true : undefined, "aria-describedby": fieldErrors[k] ? `err-${k}` : undefined });
  const total = (st) => claims.filter((c) => st.includes(String(c.status).toUpperCase())).reduce((t, c) => t + Number(c.amount || 0), 0);

  return (
    <div className="space-y-8">
      <Alert type="error" message={error} onClose={() => setError("")} />

      <section aria-labelledby="new-claim">
        <h2 id="new-claim" className="mb-3 text-lg font-semibold text-slate-100">New expense claim</h2>
        <form onSubmit={submit} noValidate className="grid gap-4 rounded-2xl border border-white/10 bg-white/5 p-4 sm:grid-cols-2">
          <div className="sm:col-span-2">
            <label htmlFor="exp-title" className="mb-1 block text-xs text-slate-400">What was it for?</label>
            <input id="exp-title" value={form.title} onChange={set("title")} maxLength={200} placeholder="e.g. Client visit cab" className={field} {...ariaFor("title")} />
            {errText("title")}
          </div>
          <div>
            <label htmlFor="exp-cat" className="mb-1 block text-xs text-slate-400">Category</label>
            <select id="exp-cat" value={form.category} onChange={set("category")} className={field}>
              {EXPENSE_CATEGORIES.map((c) => <option key={c} value={c} className="text-black">{label(c)}</option>)}
            </select>
          </div>
          <div>
            <label htmlFor="exp-amt" className="mb-1 block text-xs text-slate-400">Amount (₹)</label>
            <input id="exp-amt" type="number" inputMode="decimal" min="0.01" step="0.01" value={form.amount} onChange={set("amount")} className={field} {...ariaFor("amount")} />
            {errText("amount")}
          </div>
          <div>
            <label htmlFor="exp-date" className="mb-1 block text-xs text-slate-400">Expense date</label>
            <input id="exp-date" type="date" max={today()} value={form.expenseDate} onChange={set("expenseDate")} className={field} {...ariaFor("expenseDate")} />
            {errText("expenseDate")}
          </div>
          <div>
            <label htmlFor="exp-desc" className="mb-1 block text-xs text-slate-400">Notes (optional)</label>
            <input id="exp-desc" value={form.description} onChange={set("description")} maxLength={500} className={field} />
          </div>

          <div className="sm:col-span-2">
            <p id="receipt-label" className="mb-1 text-xs text-slate-400">Receipt (photo or PDF, up to 5 MB)</p>
            <div className="flex flex-wrap items-center gap-2" role="group" aria-labelledby="receipt-label">
              <input ref={gallery} type="file" accept="image/jpeg,image/png,image/webp,application/pdf" onChange={pick} className="hidden" aria-label="Choose a receipt file" />
              <button type="button" onClick={() => setShowCam(true)} className="inline-flex items-center gap-2 rounded-full bg-sky-500 px-4 py-2 text-sm font-semibold text-white">
                <Camera size={16} aria-hidden="true" /> Take photo
              </button>
              {showCam && (
                <SelfieCapture
                  facing="environment"
                  title="Take a photo of the receipt"
                  hint="Hold the receipt flat in good light so the amount is readable."
                  buttonText="Take photo"
                  fileName="receipt.jpg"
                  onCapture={onCamera}
                  onClose={() => setShowCam(false)}
                />
              )}
              <button type="button" onClick={() => gallery.current?.click()} className="inline-flex items-center gap-2 rounded-full bg-white/10 px-4 py-2 text-sm text-slate-200">
                <Paperclip size={16} aria-hidden="true" /> Choose file
              </button>
              {file && (
                <span className="flex items-center gap-2 text-xs text-slate-300">
                  {preview && (
                    // eslint-disable-next-line @next/next/no-img-element
                    <img src={preview} alt="Receipt preview" className="h-12 w-12 rounded-lg object-cover" />
                  )}
                  {file.name} ({Math.max(1, Math.round(file.size / 1024))} KB)
                  <button type="button" onClick={() => setFile(null)} className="rounded-full bg-white/10 px-2 py-0.5 text-slate-200" aria-label="Remove receipt">✕</button>
                </span>
              )}
            </div>
            {errText("receipt")}
          </div>

          <div className="sm:col-span-2">
            <button type="submit" disabled={busy} className="w-full rounded-full bg-sky-500 px-6 py-2.5 text-sm font-semibold text-white disabled:opacity-50 sm:w-auto">
              {busy ? "Submitting..." : "Submit claim"}
            </button>
          </div>
        </form>
      </section>

      <section aria-labelledby="my-claims">
        <h2 id="my-claims" className="mb-3 text-lg font-semibold text-slate-100">My claims</h2>
        {!loading && claims.length > 0 && (
          <div className="mb-4 grid grid-cols-3 gap-3 text-center">
            {[["Pending", total(["PENDING", "MANAGER_APPROVED", "FINANCE_APPROVED"])], ["Paid", total(["PAID"])], ["Rejected", total(["REJECTED"])]].map(([l, v]) => (
              <div key={l} className="rounded-xl border border-white/10 bg-white/5 p-3">
                <p className="text-xs text-slate-400">{l}</p>
                <p className="text-sm font-semibold text-slate-100 sm:text-lg">{formatMoney(v)}</p>
              </div>
            ))}
          </div>
        )}
        <input ref={later} type="file" accept="image/*,application/pdf" onChange={attachLater} className="hidden" aria-label="Choose a receipt to attach" />
        {loading && <ListSkeleton rows={3} label="Loading your claims" />}
        {!loading && claims.length === 0 && !error && (
          <div className="rounded-xl border border-white/10 px-4 py-10 text-center">
            <p className="font-semibold text-slate-300">No claims yet</p>
            <p className="text-sm text-slate-400">Claims you submit appear here with their approval status.</p>
          </div>
        )}
        <ul className="space-y-3">
          {claims.map((c) => {
            const st = String(c.status).toUpperCase();
            const editable = !["PAID", "REJECTED"].includes(st);
            return (
              <li key={c.id} className="rounded-xl border border-white/10 bg-white/5 p-4">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div className="min-w-0">
                    <p className="truncate font-semibold text-slate-100">{c.title}</p>
                    <p className="text-xs text-slate-400">{label(c.category)} · {formatDate(c.expenseDate)}</p>
                  </div>
                  <div className="text-right">
                    <p className="font-bold text-sky-300">{formatMoney(c.amount)}</p>
                    <span className={`mt-1 inline-block rounded-full px-2.5 py-0.5 text-xs font-medium ${STATUS_STYLE[st] || "bg-slate-600/40 text-slate-300"}`}>{label(st)}</span>
                  </div>
                </div>
                {st === "REJECTED" && c.rejectionReason && <p className="mt-2 rounded-lg bg-red-500/10 px-3 py-2 text-xs text-red-300">Reason: {c.rejectionReason}</p>}
                {c.reviewedBy && ["MANAGER_APPROVED", "FINANCE_APPROVED", "PAID", "REJECTED"].includes(st) && (
                  <p className="mt-2 text-xs text-slate-400">
                    {st === "REJECTED" ? "Rejected" : "Last approved"} by {c.reviewedBy}{c.reviewedAt ? ` on ${formatDate(c.reviewedAt)}` : ""}
                  </p>
                )}
                {st === "PAID" && c.paymentReference && <p className="mt-2 text-xs text-slate-400">Payment ref: {c.paymentReference}</p>}
                <div className="mt-3 flex flex-wrap gap-2">
                  {c.receiptUrl
                    ? <button type="button" onClick={() => openReceipt(c)} aria-label={`View receipt for ${c.title}`} className="rounded-full bg-white/10 px-3 py-1.5 text-xs text-slate-200">View receipt</button>
                    : editable && <button type="button" onClick={() => { setAttachFor(c.id); later.current?.click(); }} aria-label={`Attach receipt to ${c.title}`} className="rounded-full bg-sky-500 px-3 py-1.5 text-xs font-semibold text-white">Attach receipt</button>}
                </div>
              </li>
            );
          })}
        </ul>
      </section>

      {receipt && <ReceiptModal receipt={receipt} onClose={closeReceipt} />}
    </div>
  );
}
