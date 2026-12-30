"use client";

import { useState, useEffect, useRef } from "react";
import { X, Upload, FileText } from "lucide-react";
import { uploadWithProgress } from "@/services/hrAdminService"; // S-42: upload with progress bar

const DOC_TYPES = [
  "Resume",
  "Aadhaar Card",
  "PAN Card",
  "Photo ID",
  "Address Proof",
  "Degree Certificate",
  "Experience Letter",
  "Other",
];

// N-43: the backend accepts only PDF / JPG, smaller than 5 MB
const ALLOWED = ["application/pdf", "image/jpeg"];
const MAX_MB = 5;

export default function UploadDocumentModal({ onClose, onUploaded }) {
  const [form, setForm] = useState({
    ownerType: "CANDIDATE",
    ownerName: "",
    email: "",
    docType: DOC_TYPES[0],
  });
  const [file, setFile] = useState(null);
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
    const submitting = useRef(false);
  const [progress, setProgress] = useState(0); // S-42
  const [preview, setPreview] = useState(""); // S-42 image preview url
  const [dragging, setDragging] = useState(false);
  const inputRef = useRef(null);

  // close with the Escape key
  useEffect(() => {
    const onKey = (e) => {
      if (e.key === "Escape" && !saving) onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose, saving]);

  const handleChange = (e) =>
    setForm((prev) => ({ ...prev, [e.target.name]: e.target.value }));

  // used by the file box AND by drag & drop
  const pickFile = (picked) => {
    setError("");
    if (preview) URL.revokeObjectURL(preview);
    setPreview("");
    if (!picked) return setFile(null);

    if (!ALLOWED.includes(picked.type)) {
      setFile(null);
      return setError("Only PDF or JPG files are allowed.");
    }
    if (picked.size > MAX_MB * 1024 * 1024) {
      setFile(null);
      return setError(`File is too big. Maximum size is ${MAX_MB} MB.`);
    }
    setFile(picked);
    if (picked.type.startsWith("image/")) setPreview(URL.createObjectURL(picked));
  };

  const handleDrop = (e) => {
    e.preventDefault();
    setDragging(false);
    if (!saving) pickFile(e.dataTransfer.files?.[0]);
  };
  const handleSubmit = async (e) => {
    e.preventDefault();
    if (submitting.current) return; // ignore a second click while the upload is running
    if (!file) return setError("Please choose a file.");
    if (form.ownerName.trim().length < 2) return setError("Enter the full name.");
    if (!/^\S+@\S+\.\S+$/.test(form.email.trim())) return setError("Enter a valid email address.");

    submitting.current = true;
    setSaving(true);
    setProgress(0);
    setError("");
    try {
      await uploadWithProgress({
        file,
        ownerType: form.ownerType,
        ownerName: form.ownerName.trim(),
        email: form.email.trim(),
        docType: form.docType,
      }, setProgress);
      await onUploaded();
    } catch (err) {
      setError(err.message || "Upload failed");
      setSaving(false);
      submitting.current = false;
    }
  };
  const inputClass =
    "w-full rounded-xl border border-white/10 bg-slate-900/60 px-4 py-2.5 text-sm text-white outline-none placeholder:text-slate-500 focus:border-sky-500";

  return (
    <div
      className="fixed inset-0 z-[80] flex items-center justify-center bg-black/60 px-4 backdrop-blur-sm"
      onClick={() => !saving && onClose()}
    >
      <form role="dialog" aria-modal="true" aria-label="Upload document"
        onSubmit={handleSubmit}
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-md rounded-2xl border border-white/10 bg-[#0b1020] p-6 shadow-2xl"
      >
        <div className="mb-4 flex items-start justify-between">
          <div>
            <h3 className="text-lg font-semibold text-slate-100">
              Upload document
            </h3>
            <p className="mt-1 text-sm text-slate-400">
              Add a document for a candidate or an employee.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={saving}
            className="rounded-full p-2 text-slate-400 transition hover:bg-white/10 hover:text-white"
            aria-label="Close"
          >
            <X size={18} />
          </button>
        </div>

        <div className="space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="mb-1.5 block text-xs text-slate-400">Belongs to</label>
              <select aria-label="Belongs to"
                name="ownerType"
                value={form.ownerType}
                onChange={handleChange}
                className={inputClass}
              >
                <option value="CANDIDATE" className="bg-slate-900">Candidate</option>
                <option value="EMPLOYEE" className="bg-slate-900">Employee</option>
              </select>
            </div>
            <div>
              <label className="mb-1.5 block text-xs text-slate-400">Document type</label>
              <select aria-label="Document type"
                name="docType"
                value={form.docType}
                onChange={handleChange}
                className={inputClass}
              >
                {DOC_TYPES.map((t) => (
                  <option key={t} value={t} className="bg-slate-900">
                    {t}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div>
            <label className="mb-1.5 block text-xs text-slate-400">Full name</label>
            <input aria-label="Full name"
              name="ownerName"
              value={form.ownerName}
              onChange={handleChange}
              required
              placeholder="Praveen Veeranki"
              className={inputClass}
            />
          </div>

          <div>
            <label className="mb-1.5 block text-xs text-slate-400">Email</label>
            <input aria-label="Email"
              type="email"
              name="email"
              value={form.email}
              onChange={handleChange}
              required
              placeholder="praveen@example.com"
              className={inputClass}
            />
          </div>

          {/* S-42 drag & drop zone */}
          <div>
            <label className="mb-1.5 block text-xs text-slate-400">
              File (PDF or JPG, max {MAX_MB} MB)
            </label>
            <div
              onDragOver={(e) => { e.preventDefault(); setDragging(true); }}
              onDragLeave={() => setDragging(false)}
              onDrop={handleDrop}
              onClick={() => !saving && inputRef.current?.click()}
              className={`flex cursor-pointer flex-col items-center justify-center rounded-xl border-2 border-dashed px-4 py-6 text-center transition ${
                dragging ? "border-sky-400 bg-sky-500/10" : "border-white/15 bg-slate-900/40 hover:border-sky-500/60"
              }`}
            >
              <Upload size={22} className="text-sky-400" />
              <p className="mt-2 text-sm text-slate-200">Drag a file here, or click to choose</p>
              <input aria-label="Document file"
                ref={inputRef}
                type="file"
                hidden
                accept=".pdf,.jpg,.jpeg,application/pdf,image/jpeg"
                onChange={(e) => pickFile(e.target.files?.[0])}
              />
            </div>

            {file && (
              <div className="mt-3 flex items-center gap-3 rounded-xl border border-white/10 bg-slate-900/40 p-3">
                {preview ? (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img src={preview} alt="Preview" className="h-14 w-14 rounded-lg object-cover" />
                ) : (
                  <span className="flex h-14 w-14 items-center justify-center rounded-lg bg-red-500/10 text-red-300"><FileText size={24} /></span>
                )}
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm text-slate-100">{file.name}</p>
                  <p className="text-xs text-slate-500">{(file.size / 1024).toFixed(0)} KB</p>
                  {saving && (
                    <div className="mt-2">
                      <div className="h-2 overflow-hidden rounded-full bg-slate-800">
                        <div className="h-full rounded-full bg-sky-500 transition-all" style={{ width: `${progress}%` }} />
                      </div>
                      <p className="mt-1 text-[11px] text-slate-400">{progress}%</p>
                    </div>
                  )}
                </div>
              </div>
            )}
          </div>
        </div>

        {error && <p className="mt-3 text-sm text-red-400">{error}</p>}

        <div className="mt-5 flex justify-end gap-3">
          <button
            type="button"
            onClick={onClose}
            disabled={saving}
            className="rounded-full bg-slate-700/40 px-5 py-2.5 text-sm font-medium text-slate-300 transition hover:bg-slate-700/70"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={saving}
            className="flex items-center gap-2 rounded-full bg-sky-500 px-5 py-2.5 text-sm font-semibold text-white transition hover:bg-sky-400 disabled:opacity-50"
          >
            <Upload size={15} />
            {saving ? "Uploading..." : "Upload"}
          </button>
        </div>
      </form>
    </div>
  );
}
