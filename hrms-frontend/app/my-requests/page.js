"use client";

// Employee self-service: request overtime and fix a missed punch.
//  - Overtime  -> POST /overtime/requests            { otDate, otHours, reason }
//  - Missed punch -> POST /attendance/regularizations { employeeId, attendanceDate, missedType, requestedCheckIn, requestedCheckOut, reason }
// The manager / HR then see the request on "OT & Regularization" (status PENDING).
import { useCallback, useEffect, useState } from "react";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import { getMyOvertime, getMyRegularizations, submitOvertime, submitRegularization } from "@/services/workflowService";
import { useSession } from "@/services/features/utils/useSession";
import { friendlyError } from "@/services/friendlyError";

// local date (toISOString() is UTC: in India it gives YESTERDAY until 05:30 in the morning)
const today = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
// The backend regularization endpoint accepts JSON only (a file upload gives
// "Content-Type multipart/form-data is not supported"). Set this to true ONLY after Naresh adds proof upload.
const PROOF_UPLOAD_SUPPORTED = false;
const MISSED = [
  { value: "CHECK_IN", label: "Forgot to check in" },
  { value: "CHECK_OUT", label: "Forgot to check out" },
  { value: "BOTH", label: "Missed both" },
];
const withSeconds = (t) => (t && t.length === 5 ? `${t}:00` : t || null); // "09:30" -> "09:30:00"

const field = "w-full rounded-lg border border-white/10 bg-slate-950 px-3 py-2 text-sm text-slate-100";
const label = "mb-1 block text-xs font-medium text-slate-300";

export default function MyRequestsPage() {
  const { employeeId, ready } = useSession();
  const [ot, setOt] = useState({ otDate: today(), otHours: "2", reason: "" });
  const [mp, setMp] = useState({ attendanceDate: today(), missedType: "CHECK_IN", requestedCheckIn: "09:30", requestedCheckOut: "18:30", reason: "" });
  const [otList, setOtList] = useState([]);
  const [mpList, setMpList] = useState([]);
  const [proof, setProof] = useState(null); // T-04 missed-punch proof file
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const load = useCallback(async () => {
    // each list loads on its own, so one failing list does not hide the other
    const [ra, rb] = await Promise.allSettled([getMyOvertime(), getMyRegularizations()]);
    // only my own rows (the list may also hold other people's rows for a manager)
    const mine = (r) => r.employeeId === undefined || r.employeeId === null || Number(r.employeeId) === Number(employeeId);
    if (ra.status === "fulfilled") setOtList(employeeId ? ra.value.filter(mine) : ra.value);
    if (rb.status === "fulfilled") setMpList(employeeId ? rb.value.filter(mine) : rb.value);
    const failed = ra.status === "rejected" ? ra.reason : rb.status === "rejected" ? rb.reason : null;
    if (failed) setError(`Could not load your request list. ${friendlyError(failed, "My requests")}`);
  }, [employeeId]);

  useEffect(() => {
    if (ready) queueMicrotask(load);
  }, [ready, load]);

  const sendOt = async (e) => {
    e.preventDefault();
    setError("");
    setNotice("");
    const hours = Number(ot.otHours);
    if (!ot.otDate || !(hours > 0 && hours <= 12)) return setError("Enter a date and overtime hours between 0.5 and 12.");
    if (ot.otDate < today()) return setError("Overtime cannot be requested for a past date.");
    if (!ot.reason.trim()) return setError("Please write a reason.");
    setBusy("ot");
    try {
      await submitOvertime({ otDate: ot.otDate, otHours: hours, reason: ot.reason.trim() });
      setNotice("Overtime request sent to your manager.");
      setOt((v) => ({ ...v, reason: "" }));
      await load();
    } catch (err) {
      setError(friendlyError(err, "Overtime request"));
    } finally {
      setBusy("");
    }
  };

  const sendMp = async (e) => {
    e.preventDefault();
    setError("");
    setNotice("");
    if (!employeeId) return setError("Your login is not linked to an employee record. Ask HR to link your email.");
    if (!mp.attendanceDate) return setError("Choose the date you missed.");
    if (!mp.reason.trim()) return setError("Please write a reason.");
    if (PROOF_UPLOAD_SUPPORTED && !proof) return setError("Please attach proof (PDF, JPG or PNG, up to 5 MB).");
    setBusy("mp");
    try {
      await submitRegularization({
        employeeId: Number(employeeId),
        attendanceDate: mp.attendanceDate,
        missedType: mp.missedType,
        requestedCheckIn: withSeconds(mp.requestedCheckIn),
        requestedCheckOut: withSeconds(mp.requestedCheckOut),
        reason: mp.reason.trim(),
        ...(PROOF_UPLOAD_SUPPORTED ? { proof } : {}),
      });
      setNotice("Missed-punch request sent to your manager.");
      setMp((v) => ({ ...v, reason: "" }));
      setProof(null);
      await load();
    } catch (err) {
      setError(friendlyError(err, "Missed-punch request"));
    } finally {
      setBusy("");
    }
  };

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">My requests</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">Ask for overtime or correct a missed punch. Your manager approves, then HR finalizes missed punches.</p>
      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}
      {notice && <Alert type="success" message={notice} onClose={() => setNotice("")} className="mb-4" />}

      <div className="grid gap-6 lg:grid-cols-2">
        <section aria-label="Request overtime" className="rounded-2xl border border-white/10 bg-white/[.03] p-5">
          <h2 className="mb-3 text-base font-semibold text-slate-100">Request overtime</h2>
          <form onSubmit={sendOt} className="space-y-3">
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label htmlFor="otDate" className={label}>Date</label>
                <input id="otDate" type="date" min={today()} value={ot.otDate} onChange={(e) => setOt({ ...ot, otDate: e.target.value })} className={field} required />
              </div>
              <div>
                <label htmlFor="otHours" className={label}>Hours</label>
                <input id="otHours" type="number" min="0.5" max="12" step="0.5" value={ot.otHours} onChange={(e) => setOt({ ...ot, otHours: e.target.value })} className={field} required />
              </div>
            </div>
            <div>
              <label htmlFor="otReason" className={label}>Reason</label>
              <textarea id="otReason" rows={3} value={ot.reason} onChange={(e) => setOt({ ...ot, reason: e.target.value })} className={field} placeholder="e.g. Release deployment support" required />
            </div>
            <button type="submit" disabled={busy === "ot"} className="rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white disabled:opacity-50">
              {busy === "ot" ? "Sending..." : "Send overtime request"}
            </button>
          </form>
          <List title="My overtime requests" rows={otList} line={(r) => `${r.otDate || r.date || "-"} - ${r.otHours ?? r.hours ?? "?"} h - ${r.reason || ""}`} />
        </section>

        <section aria-label="Request missed punch" className="rounded-2xl border border-white/10 bg-white/[.03] p-5">
          <h2 className="mb-3 text-base font-semibold text-slate-100">Missed punch</h2>
          <form onSubmit={sendMp} className="space-y-3">
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label htmlFor="mpDate" className={label}>Date you missed</label>
                <input id="mpDate" type="date" max={today()} value={mp.attendanceDate} onChange={(e) => setMp({ ...mp, attendanceDate: e.target.value })} className={field} required />
              </div>
              <div>
                <label htmlFor="mpType" className={label}>What did you miss?</label>
                <select id="mpType" value={mp.missedType} onChange={(e) => setMp({ ...mp, missedType: e.target.value })} className={field}>
                  {MISSED.map((m) => <option key={m.value} value={m.value}>{m.label}</option>)}
                </select>
              </div>
              <div>
                <label htmlFor="mpIn" className={label}>Check-in time</label>
                <input id="mpIn" type="time" value={mp.requestedCheckIn} onChange={(e) => setMp({ ...mp, requestedCheckIn: e.target.value })} className={field} />
              </div>
              <div>
                <label htmlFor="mpOut" className={label}>Check-out time</label>
                <input id="mpOut" type="time" value={mp.requestedCheckOut} onChange={(e) => setMp({ ...mp, requestedCheckOut: e.target.value })} className={field} />
              </div>
            </div>
            <div>
              <label htmlFor="mpReason" className={label}>Reason</label>
              <textarea id="mpReason" rows={3} value={mp.reason} onChange={(e) => setMp({ ...mp, reason: e.target.value })} className={field} placeholder="e.g. Forgot badge punch at entry" required />
            </div>
            {PROOF_UPLOAD_SUPPORTED && (
            <div>
              <label htmlFor="mpProof" className={label}>Proof (required)</label>
              <input id="mpProof" type="file" accept="application/pdf,image/jpeg,image/png" required
                onChange={(e) => {
                  const f = e.target.files?.[0] || null;
                  if (f && !["application/pdf", "image/jpeg", "image/png"].includes(f.type)) { setProof(null); e.target.value = ""; return setError("Proof must be a PDF, JPG or PNG file."); }
                  if (f && f.size > 5 * 1024 * 1024) { setProof(null); e.target.value = ""; return setError("Proof must be smaller than 5 MB."); }
                  setError("");
                  setProof(f);
                }}
                className={`${field} file:mr-3 file:rounded-full file:border-0 file:bg-sky-500 file:px-3 file:py-1 file:text-sm file:font-semibold file:text-white`} />
              {proof && <p className="mt-1 text-xs text-slate-400">Selected: {proof.name}</p>}
            </div>
            )}
            <button type="submit" disabled={busy === "mp"} className="rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white disabled:opacity-50">
              {busy === "mp" ? "Sending..." : "Send missed-punch request"}
            </button>
          </form>
          <List title="My missed-punch requests" rows={mpList} line={(r) => `${r.attendanceDate || r.date || "-"} - ${r.missedType || ""} ${r.requestedCheckIn || "-"} to ${r.requestedCheckOut || "-"}`} />
        </section>
      </div>
    </MainLayout>
  );
}

function List({ title, rows, line }) {
  return (
    <div className="mt-5">
      <h3 className="mb-2 text-sm font-semibold text-slate-300">{title}</h3>
      {rows.length === 0 ? (
        <p className="text-xs text-slate-500">Nothing sent yet.</p>
      ) : (
        <ul className="space-y-2">
          {rows.map((r) => (
            <li key={r.id} className="flex items-center justify-between gap-3 rounded-xl border border-white/10 bg-slate-900 px-3 py-2 text-xs text-slate-300">
              <span className="min-w-0 truncate">{line(r)}</span>
              <span className="shrink-0 rounded-full bg-white/10 px-2 py-0.5 text-[11px] font-semibold text-slate-200">{String(r.status || "PENDING").replace(/_/g, " ")}</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
