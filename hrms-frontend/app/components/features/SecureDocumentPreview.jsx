"use client";

// T-25  Secure document preview (payslips).
//  - the file is fetched WITH the login token (load = () => fetchBlobUrl(...)), so the browser never gets a
//    public link and the storage / server path is never shown or copyable
//  - the page only ever sees a temporary blob: URL, which is destroyed (revoked) when the preview closes
//  - right-click menu is switched off inside the preview
// Usage:
//   <SecureDocumentPreview load={() => getPayslipPdfUrl(id)} title="Payslip - Oct 2026" fileName="payslip-2026-10.pdf" onClose={...} />
import { useEffect, useRef, useState } from "react";
import dynamic from "next/dynamic";
import useDialogA11y from "../common/useDialogA11y.js";

// react-pdf only works in the browser
const PayslipPDFViewer = dynamic(() => import("./PayslipPDFViewer.jsx"), { ssr: false, loading: () => null });

// loading / error dialog (own component so its focus trap ends when the PDF viewer takes over)
function StatusDialog({ title, error, onClose }) {
  const stateRef = useDialogA11y(onClose);
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-3" onClick={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label={title}
        ref={stateRef}
        tabIndex={-1}
        className="w-full max-w-sm rounded-2xl bg-[#111833] p-6 text-center shadow-xl"
        onClick={(e) => e.stopPropagation()}
      >
        {error ? (
          <p role="alert" className="rounded-lg border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-300">{error}</p>
        ) : (
          <p role="status" className="py-6 text-sm text-slate-300">Opening {title}...</p>
        )}
        <button type="button" onClick={onClose} className="mt-4 rounded-lg bg-slate-800 px-4 py-2 text-sm text-slate-300 hover:bg-white/10">Close</button>
      </div>
    </div>
  );
}

export default function SecureDocumentPreview({ load, title, fileName, onClose }) {
  const [url, setUrl] = useState("");
  const [error, setError] = useState("");
  const urlRef = useRef("");

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const blobUrl = await load();
        if (cancelled) {
          URL.revokeObjectURL(blobUrl);
          return;
        }
        urlRef.current = blobUrl;
        setUrl(blobUrl);
      } catch (e) {
        if (!cancelled) setError(e?.message || "Could not open the document.");
      }
    })();
    return () => {
      cancelled = true;
      if (urlRef.current) {
        URL.revokeObjectURL(urlRef.current); // the temporary link stops working
        urlRef.current = "";
      }
    };
    // load once when the preview opens
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  if (url) {
    return (
      <div onContextMenu={(e) => e.preventDefault()}>
        <PayslipPDFViewer url={url} title={title} fileName={fileName} onClose={onClose} />
      </div>
    );
  }

  return <StatusDialog title={title} error={error} onClose={onClose} />;
}
