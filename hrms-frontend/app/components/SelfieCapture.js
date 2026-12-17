"use client";

// T-02  Liveness selfie for check-in.
//  - opens the FRONT camera with getUserMedia and shows a live preview
//  - "Take selfie" grabs one frame as a JPEG (mirrored preview, un-mirrored photo)
//  - if getUserMedia is not available (old browser / http), falls back to the phone camera app through
//    <input type="file" capture="user">
//  - the camera is always switched off when the dialog closes
//  - onCapture(file) gets a JPEG File. onClose() closes without a photo.
import { useCallback, useEffect, useRef, useState } from "react";
import { Camera, RefreshCw, X } from "lucide-react";
import useDialogA11y from "./common/useDialogA11y";

const MAX_SIDE = 960; // keeps the upload small (well below the 5 MB limit)

// Defaults = the check-in selfie. The expense page reuses this dialog with facing="environment" (rear camera).
export default function SelfieCapture({
  onCapture,
  onClose,
  facing = "user",
  title = "Take a selfie to check in",
  hint = "Look at the camera in good light. Your photo is sent only to your HR record.",
  buttonText = "Take selfie",
  fileName = "selfie.jpg",
}) {
  const mirror = facing === "user";
  const dialogRef = useDialogA11y(onClose);
  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const fileRef = useRef(null);
  const [ready, setReady] = useState(false);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const canStream = typeof navigator !== "undefined" && !!navigator.mediaDevices?.getUserMedia;

  const stop = useCallback(() => {
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
  }, []);

  const start = useCallback(async () => {
    setError("");
    setReady(false);
    if (!canStream) {
      setError("Live camera is not available here. Use the button below to open your camera app.");
      return;
    }
    try {
      stop();
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: facing, width: { ideal: 1280 }, height: { ideal: 720 } },
        audio: false,
      });
      streamRef.current = stream;
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play().catch(() => {});
      }
      setReady(true);
    } catch (e) {
      setError(
        e?.name === "NotAllowedError" || e?.name === "SecurityError"
          ? "Camera permission is denied. Allow the camera in your browser settings to check in."
          : e?.name === "NotFoundError"
            ? "No camera was found on this device."
            : "Could not start the camera. Close other apps that use it and try again."
      );
    }
  }, [canStream, stop, facing]);

  useEffect(() => {
    queueMicrotask(start);
    return stop;
  }, [start, stop]);

  const toJpeg = (source, w, h) =>
    new Promise((resolve) => {
      const scale = Math.min(1, MAX_SIDE / Math.max(w, h));
      const canvas = document.createElement("canvas");
      canvas.width = Math.round(w * scale);
      canvas.height = Math.round(h * scale);
      canvas.getContext("2d").drawImage(source, 0, 0, canvas.width, canvas.height);
      canvas.toBlob((blob) => resolve(blob), "image/jpeg", 0.85);
    });

  const snap = async () => {
    const v = videoRef.current;
    if (!v || !v.videoWidth || busy) return;
    setBusy(true);
    const blob = await toJpeg(v, v.videoWidth, v.videoHeight);
    setBusy(false);
    if (!blob) return setError("Could not take the photo. Try again.");
    stop();
    onCapture(new File([blob], fileName, { type: "image/jpeg" }));
  };

  const pickFromCameraApp = async (e) => {
    const f = e.target.files?.[0];
    e.target.value = "";
    if (!f) return;
    if (!f.type.startsWith("image/")) return setError("Please take a photo (an image file).");
    setBusy(true);
    try {
      const bmp = await createImageBitmap(f);
      const blob = await toJpeg(bmp, bmp.width, bmp.height);
      stop();
      onCapture(new File([blob || f], fileName, { type: "image/jpeg" }));
    } catch {
      stop();
      onCapture(f);
    }
    setBusy(false);
  };

  return (
    <div className="fixed inset-0 z-[60] flex items-end justify-center bg-black/70 p-0 sm:items-center sm:p-4" onClick={onClose}>
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="selfie-title"
        tabIndex={-1}
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-md rounded-t-2xl bg-[#111833] p-5 shadow-xl sm:rounded-2xl"
      >
        <div className="mb-3 flex items-start justify-between gap-3">
          <div>
            <h2 id="selfie-title" className="text-lg font-semibold text-slate-100">{title}</h2>
            <p className="text-xs text-slate-400">{hint}</p>
          </div>
          <button type="button" onClick={onClose} aria-label="Close camera" className="rounded-full p-2 text-slate-400 hover:bg-white/10">
            <X size={18} />
          </button>
        </div>

        {error && (
          <p role="alert" className="mb-3 rounded-lg border border-red-500/30 bg-red-500/10 px-3 py-2 text-sm text-red-300">{error}</p>
        )}

        {canStream && !error && (
          <div className="relative overflow-hidden rounded-xl bg-black">
            <video ref={videoRef} playsInline muted aria-label="Camera preview" className={`aspect-[4/3] w-full object-cover ${mirror ? "-scale-x-100" : ""}`} />
            {!ready && <p className="absolute inset-0 flex items-center justify-center text-sm text-slate-300" role="status">Starting camera...</p>}
          </div>
        )}

        <div className="mt-4 flex flex-wrap justify-end gap-2">
          {canStream && !error && (
            <button type="button" onClick={snap} disabled={!ready || busy}
              className="inline-flex items-center gap-2 rounded-xl bg-sky-500 px-5 py-2.5 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50">
              <Camera size={16} /> {busy ? "Please wait..." : buttonText}
            </button>
          )}
          {error && canStream && (
            <button type="button" onClick={start}
              className="inline-flex items-center gap-2 rounded-xl bg-slate-700/60 px-4 py-2.5 text-sm font-semibold text-slate-200 hover:bg-slate-700">
              <RefreshCw size={15} /> Try again
            </button>
          )}
          {!canStream && (
            <>
              <input ref={fileRef} type="file" accept="image/*" capture={facing} onChange={pickFromCameraApp} className="hidden" aria-label="Open camera app to take a selfie" />
              <button type="button" onClick={() => fileRef.current?.click()}
                className="inline-flex items-center gap-2 rounded-xl bg-sky-500 px-5 py-2.5 text-sm font-semibold text-white hover:bg-sky-600">
                <Camera size={16} /> Open camera app
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  );
}
