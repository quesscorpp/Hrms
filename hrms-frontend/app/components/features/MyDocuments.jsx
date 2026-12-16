"use client";

// T-01  ESS "My Documents": grid of my documents with status, clear rejection reasons and upload / re-upload.
// Cards stack in ONE column on phones (grid-cols-1) and widen on tablets and computers.
import { useCallback, useEffect, useMemo, useState } from "react";
import Alert from "./Alert.jsx";
import StatusBadge from "./StatusBadge.jsx";
import { CardGridSkeleton } from "../Skeleton.js";
import { useToast } from "./ToastProvider.jsx";
import { fetchBlobUrl } from "../../../services/api.js";
import { ENDPOINTS } from "../../../services/endpoints.js";
import { DOCUMENT_TYPES } from "../../../services/features/config/documentTypes.js";
import { getEmployeeDocuments, uploadEmployeeDocument } from "../../../services/features/onboardingService.js";
import { callApi } from "../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../services/features/utils/getErrorMessage.js";

const MAX_MB = 5;

// Opens the file through the token-secured download API; uses the old link while that API is not deployed.
async function openDocument(doc, onError) {
  const tab = window.open("", "_blank"); // open first so the browser does not block it
  if (!tab) return onError("Allow pop-ups to view the file.");
  tab.opener = null;
  try {
    tab.location.href = await fetchBlobUrl(ENDPOINTS.documentDownload(doc.documentId));
  } catch {
    if (doc.fileUrl) tab.location.href = doc.fileUrl;
    else { tab.close(); onError("Could not open the file."); }
  }
}
const ALLOWED = ["application/pdf", "image/png", "image/jpeg"];
const CAN_UPLOAD = ["NOT_UPLOADED", "REJECTED", "REQUEST_REUPLOAD"];

export default function MyDocuments({ employeeId }) {
  const toast = useToast();
  const [docs, setDocs] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [uploading, setUploading] = useState(null);

  const load = useCallback(async () => {
    setLoading(true);
    const r = await callApi(() => getEmployeeDocuments(employeeId));
    if (r.ok) {
      const d = r.data;
      setDocs(Array.isArray(d) ? d : d?.documents ?? []);
      setError("");
    } else {
      setError(getErrorMessage(r));
    }
    setLoading(false);
  }, [employeeId]);

  useEffect(() => { if (employeeId) queueMicrotask(load); }, [employeeId, load]);
  const busy = loading && Boolean(employeeId); // nothing to load without an employee id

  // one card for every required document type (+ any extra type the server returned)
  const items = useMemo(() => {
    const byType = {};
    docs.forEach((d) => { byType[d.documentType] = d; });
    const list = DOCUMENT_TYPES.map((t) => ({ type: t.value, label: t.label, doc: byType[t.value] || null }));
    docs.filter((d) => !DOCUMENT_TYPES.some((t) => t.value === d.documentType))
      .forEach((d) => list.push({ type: d.documentType, label: d.documentType, doc: d }));
    return list.map((i) => ({ ...i, status: i.doc ? String(i.doc.verificationStatus).toUpperCase() : "NOT_UPLOADED" }));
  }, [docs]);

  const onFile = async (item, e) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    if (!ALLOWED.includes(file.type)) return toast.error("Only PDF, PNG or JPG files are allowed.");
    if (file.size > MAX_MB * 1024 * 1024) return toast.error(`File must be smaller than ${MAX_MB} MB.`);
    setUploading(item.type);
    const r = await callApi(() => uploadEmployeeDocument(employeeId, file, item.type));
    setUploading(null);
    if (r.ok) { toast.success(`${item.label} uploaded. HR will verify it.`); load(); }
    else toast.error(getErrorMessage(r));
  };

  if (!employeeId) {
    return <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-6 text-center text-sm text-slate-400">Your login is not linked to an employee record, so there are no documents to show.</p>;
  }

  const verified = items.filter((i) => i.status === "VERIFIED").length;

  return (
    <div>
      <Alert type="error" message={error} />
      {!busy && (
        <p className="mb-4 text-sm text-slate-400" aria-live="polite">{verified} of {items.length} documents verified</p>
      )}
      {busy && <CardGridSkeleton cards={4} label="Loading your documents" />}
      {!busy && (
        <ul className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4" aria-label="My documents">
          {items.map((item) => {
            const reason = item.doc?.rejectionReason;
            const needsAction = item.status === "REJECTED" || item.status === "REQUEST_REUPLOAD";
            return (
              <li key={item.type} className="flex flex-col rounded-2xl border border-white/10 bg-white/5 p-4">
                <div className="flex items-start justify-between gap-2">
                  <h3 className="font-semibold text-slate-100">{item.label}</h3>
                  <StatusBadge status={item.status} />
                </div>

                {needsAction && (
                  <div role="alert" className="mt-3 rounded-lg border border-red-500/30 bg-red-500/10 p-3 text-sm text-red-300">
                    <p className="font-semibold">{item.status === "REJECTED" ? "Rejected" : "Please upload again"}</p>
                    <p className="mt-1">{reason || "No reason was given. Please contact HR."}</p>
                  </div>
                )}

                <div className="mt-auto flex flex-wrap items-center gap-3 pt-4">
                  {item.doc && (
                    <button type="button" onClick={() => openDocument(item.doc, toast.error)} aria-label={`View ${item.label}`} className="text-sm text-sky-400 hover:underline">View file</button>
                  )}
                  {CAN_UPLOAD.includes(item.status) && (
                    <label className={`cursor-pointer rounded-lg bg-sky-500 px-4 py-2 text-sm font-medium text-white ${uploading === item.type ? "pointer-events-none opacity-60" : ""}`}>
                      {uploading === item.type ? "Uploading..." : item.status === "NOT_UPLOADED" ? "Upload" : "Upload again"}
                      <input type="file" accept=".pdf,.png,.jpg,.jpeg" className="sr-only" aria-label={`Upload ${item.label}`} onChange={(e) => onFile(item, e)} />
                    </label>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
