"use client";

// T-01  My Documents (employee self-service)
//  - grid of my uploaded documents: type, file name, upload date, status
//  - REJECTED / re-upload requested documents show the reason clearly in a red box
//  - "View" opens the file through a token-secured download (blob: URL, never a storage path)
//  - upload (or re-upload) a document: PDF / JPG, up to 5 MB, phone camera supported
// Backend (Naresh): GET /api/v1/documents, GET /api/v1/documents/{id}/download, POST /api/v1/documents (multipart),
//                   rejectionReason on rejected documents.
import { useCallback, useEffect, useRef, useState } from "react";
import dynamic from "next/dynamic";
import { Camera, FileText, RefreshCw, Upload, X } from "lucide-react";
import Alert from "../common/Alert";
import StatusBadge from "../common/StatusBadge";
import useDialogA11y from "../common/useDialogA11y";
import { CardGridSkeleton } from "../Skeleton.js";
import { useToast } from "./ToastProvider.jsx";
import { getDocumentBlobUrl, getMyDocuments, uploadMyDocument } from "../../../services/documentService";
import { readSession } from "../../../services/features/utils/useSession.js";

const SecureDocumentPreview = dynamic(() => import("./SecureDocumentPreview.jsx"), { ssr: false, loading: () => null });

const DOC_TYPES = ["Aadhaar Card", "PAN Card", "Photo ID", "Address Proof", "Degree Certificate", "Experience Letter", "Resume", "Other"];
const ALLOWED = ["application/pdf", "image/jpeg"];
const MAX_MB = 5;

const isPdf = (d) => /pdf/i.test(d.fileType || "") || /\.pdf$/i.test(d.fileName || "");

// image documents: own small viewer (the PDF viewer only handles PDFs)
function ImagePreview({ doc, onClose }) {
  const ref = useDialogA11y(onClose);
  const [url, setUrl] = useState("");
  const [error, setError] = useState("");
  useEffect(() => {
    let alive = true;
    let made = "";
    getDocumentBlobUrl(doc.id)
      .then((u) => {
        if (!alive) return URL.revokeObjectURL(u);
        made = u;
        setUrl(u);
      })
      .catch((e) => alive && setError(e.message || "Could not open the document."));
    return () => {
      alive = false;
      if (made) URL.revokeObjectURL(made); // the temporary link stops working
    };
  }, [doc.id]);
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-3" onClick={onClose}>
      <div ref={ref} role="dialog" aria-modal="true" aria-label={doc.docType} tabIndex={-1}
        className="max-h-[90vh] w-full max-w-2xl overflow-auto rounded-2xl bg-[#111833] p-4" onClick={(e) => e.stopPropagation()}>
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-semibold text-slate-100">{doc.docType}</h2>
          <button type="button" onClick={onClose} aria-label="Close preview" className="rounded-full p-2 text-slate-400 hover:bg-white/10"><X size={18} /></button>
        </div>
        {error ? <p role="alert" className="rounded-lg border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-300">{error}</p>
          : !url ? <p role="status" className="py-10 text-center text-sm text-slate-300">Opening...</p>
          // eslint-disable-next-line @next/next/no-img-element
          : <img src={url} alt={`${doc.docType} - ${doc.fileName}`} onContextMenu={(e) => e.preventDefault()} className="mx-auto max-h-[75vh] rounded-lg" />}
      </div>
    </div>
  );
}

export default function MyDocuments() {
  const toast = useToast();
  const [docs, setDocs] = useState(null); // null = loading
  const [error, setError] = useState("");
  const [viewing, setViewing] = useState(null);
  const [docType, setDocType] = useState(DOC_TYPES[0]);
  const [file, setFile] = useState(null);
  const [uploading, setUploading] = useState(false);
    const uploadingRef = useRef(false);
  const fileRef = useRef(null);
  const cameraRef = useRef(null);

  const load = useCallback(async () => {
    setError("");
    try {
      const { email } = JSON.parse(localStorage.getItem("user") || "{}");
      setDocs(await getMyDocuments(email));
    } catch (e) {
      setDocs([]);
      setError(e.message || "Could not load your documents.");
    }
  }, []);

  useEffect(() => {
    queueMicrotask(load);
  }, [load]);

  const pick = (e) => {
    const f = e.target.files?.[0];
    e.target.value = "";
    if (!f) return;
    if (!ALLOWED.includes(f.type)) return setError("Only PDF or JPG files are allowed.");
    if (f.size > MAX_MB * 1024 * 1024) return setError(`The file must be smaller than ${MAX_MB} MB.`);
    setError("");
    setFile(f);
  };

  const upload = async (e) => {
    e.preventDefault();
       if (!file) return setError("Choose a file first.");
    if (uploadingRef.current) return; // ignore a second click while the upload runs
    uploadingRef.current = true;
    setUploading(true);
    setError("");
    try {
      const user = JSON.parse(localStorage.getItem("user") || "{}");
      await uploadMyDocument({ file, ownerName: readSession().fullName || user.fullName || "", email: user.email || "", docType });
      toast.success("Document uploaded. HR will review it.");
      setFile(null);
      await load();
    } catch (err) {
      setError(err.message || "Upload failed.");
      toast.error(err.message || "Upload failed.");
    }
    setUploading(false);
  };

  const needsAction = (d) => d.status === "REJECTED" || d.status === "REQUEST_REUPLOAD";

  return (
    <div>
      <Alert type="error" message={error} />

      <form onSubmit={upload} className="mb-6 rounded-2xl border border-white/10 bg-white/[.03] p-4" aria-label="Upload a document">
        <h2 className="mb-3 text-base font-semibold text-slate-100">Upload a document</h2>
        <div className="grid gap-3 sm:grid-cols-[1fr_auto_auto] sm:items-end">
          <div>
            <label htmlFor="docType" className="mb-1 block text-xs text-slate-400">Document type</label>
            <select id="docType" value={docType} onChange={(e) => setDocType(e.target.value)}
              className="w-full rounded-lg border border-white/15 bg-transparent px-3 py-2.5 text-sm text-slate-100">
              {DOC_TYPES.map((t) => <option key={t} value={t} className="bg-slate-900 text-slate-100">{t}</option>)}
            </select>
          </div>
          <div className="flex gap-2">
            <input ref={fileRef} type="file" accept="application/pdf,image/jpeg" onChange={pick} className="hidden" aria-label="Choose a PDF or JPG file" />
            <input ref={cameraRef} type="file" accept="image/jpeg" capture="environment" onChange={pick} className="hidden" aria-label="Take a photo of the document" />
            <button type="button" onClick={() => fileRef.current?.click()} className="inline-flex items-center gap-2 rounded-xl bg-slate-700/60 px-4 py-2.5 text-sm font-semibold text-slate-200 hover:bg-slate-700"><FileText size={16} /> Choose file</button>
            <button type="button" onClick={() => cameraRef.current?.click()} className="inline-flex items-center gap-2 rounded-xl bg-slate-700/60 px-4 py-2.5 text-sm font-semibold text-slate-200 hover:bg-slate-700 md:hidden"><Camera size={16} /> Photo</button>
          </div>
          <button type="submit" disabled={uploading || !file} className="inline-flex items-center justify-center gap-2 rounded-xl bg-sky-500 px-5 py-2.5 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50">
            <Upload size={16} /> {uploading ? "Uploading..." : "Upload"}
          </button>
        </div>
        <p className="mt-2 text-xs text-slate-400">{file ? `Selected: ${file.name}` : `PDF or JPG, up to ${MAX_MB} MB.`}</p>
      </form>

      <div className="mb-3 flex items-center justify-between">
        <h2 className="text-base font-semibold text-slate-100">My documents</h2>
        <button type="button" onClick={load} className="inline-flex items-center gap-1 rounded-full px-3 py-1.5 text-sm text-slate-300 hover:bg-white/10"><RefreshCw size={14} /> Refresh</button>
      </div>

      {docs === null && <CardGridSkeleton cards={3} label="Loading your documents" />}
      {docs && docs.length === 0 && !error && <p className="rounded-xl border border-white/10 bg-white/5 px-4 py-6 text-center text-sm text-slate-400">You have not uploaded any documents yet.</p>}

      {docs && docs.length > 0 && (
        <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {docs.map((d) => (
            <li key={d.id} className={`flex flex-col rounded-2xl border p-4 ${needsAction(d) ? "border-red-500/40 bg-red-500/5" : "border-white/10 bg-white/5"}`}>
              <div className="flex items-start justify-between gap-2">
                <div className="min-w-0">
                  <p className="truncate font-semibold text-slate-100">{d.docType}</p>
                  <p className="truncate text-xs text-slate-400" title={d.fileName}>{d.fileName || "-"}</p>
                </div>
                <StatusBadge status={d.status} />
              </div>
              <p className="mt-2 text-xs text-slate-400">Uploaded: {d.uploadedOn || "-"}</p>
              {needsAction(d) && (
                <p role="alert" className="mt-3 rounded-lg border border-red-500/30 bg-red-500/10 px-3 py-2 text-sm text-red-200">
                  <span className="font-semibold">{d.status === "REJECTED" ? "Rejected" : "Re-upload requested"}:</span>{" "}
                  {d.remarks || "No reason was given. Please contact HR."}
                  <span className="mt-1 block text-xs text-red-300">Upload a corrected file above (same document type).</span>
                </p>
              )}
              <div className="mt-auto pt-3">
                <button type="button" onClick={() => setViewing(d)} className="rounded-full bg-sky-500/15 px-4 py-1.5 text-sm font-medium text-sky-300 hover:bg-sky-500/25">View</button>
              </div>
            </li>
          ))}
        </ul>
      )}

      {viewing && (isPdf(viewing)
        ? <SecureDocumentPreview load={() => getDocumentBlobUrl(viewing.id)} title={viewing.docType} fileName={viewing.fileName || "document.pdf"} onClose={() => setViewing(null)} />
        : <ImagePreview doc={viewing} onClose={() => setViewing(null)} />)}
    </div>
  );
}
