"use client";

// T-02 secure check-in + T-03 breaks and live active-hours timer.
//
// What this file checks BEFORE anything is sent (all block the check-in and show an error toast):
//   1. Network: device must be online, and (optionally) not on mobile data, because office check-in is Wi-Fi only.
//   2. Device binding: the first device that checks in is remembered; any other device is blocked.
//   3. Location: permission must be allowed, and the GPS reading must be accurate enough.
//   4. Selfie: the camera photo is required (liveness).
// A browser CANNOT read the Wi-Fi name, so the real Wi-Fi / geofence match is done by the SERVER;
// its message ("outside office area", "different device", ...) is shown here as a toast.
import { useEffect, useRef, useState } from "react";
import { useSession } from "../../../services/features/utils/useSession";
import { getTodayAttendance, checkOut } from "../../../services/attendanceService";
import { secureCheckIn, startBreak, endBreak, getDeviceId, getLocalBreaks } from "../../../services/features/attendanceExtrasService";
import { useToast } from "./ToastProvider";

const REQUIRE_WIFI = true;       // set false if staff may check in from mobile data
const MAX_ACCURACY_M = 150;      // GPS reading worse than this (metres) is rejected

const pad = (n) => String(n).padStart(2, "0");
const hms = (ms) => { const s = Math.max(0, Math.floor(ms / 1000)); return `${pad(Math.floor(s / 3600))}:${pad(Math.floor((s % 3600) / 60))}:${pad(s % 60)}`; };

function toMs(v) {
  if (!v) return null;
  if (Array.isArray(v)) return v.length >= 5 ? new Date(v[0], v[1] - 1, v[2], v[3], v[4], v[5] || 0).getTime() : null;
  const str = String(v);
  if (/^\d{2}:\d{2}/.test(str)) { const [h, m, s] = str.split(":").map(Number); const d = new Date(); d.setHours(h, m, s || 0, 0); return d.getTime(); }
  const ms = Date.parse(str);
  return Number.isNaN(ms) ? null : ms;
}

// ---------- device binding (client side) ----------
const boundKey = (employeeId) => `hrms-bound-device:${employeeId}`;
function checkDeviceBinding(employeeId, serverDeviceId) {
  const current = getDeviceId();
  if (!current) return "This browser cannot store a device ID. Allow site data and try again.";
  // the server is the source of truth when it sends the registered device
  if (serverDeviceId && String(serverDeviceId) !== String(current)) {
    return "This account is linked to a different device. Ask HR to reset your device.";
  }
  try {
    const saved = localStorage.getItem(boundKey(employeeId));
    if (saved && saved !== current) return "This account is linked to a different device. Ask HR to reset your device.";
  } catch { /* storage blocked: the server still enforces the binding */ }
  return "";
}
function rememberDevice(employeeId) {
  try { const id = getDeviceId(); if (id) localStorage.setItem(boundKey(employeeId), id); } catch { /* ignore */ }
}

// ---------- network ----------
function checkNetwork() {
  if (typeof navigator !== "undefined" && navigator.onLine === false) return "You are offline. Connect to the office Wi-Fi to check in.";
  const type = navigator.connection?.type; // only Android Chrome reports this
  if (REQUIRE_WIFI && type === "cellular") return "You are on mobile data. Connect to the office Wi-Fi to check in.";
  return "";
}

// ---------- location ----------
async function locationPermissionState() {
  try { return (await navigator.permissions?.query({ name: "geolocation" }))?.state || "prompt"; } catch { return "prompt"; }
}
const getPosition = () => new Promise((resolve, reject) => {
  if (!navigator.geolocation) return reject(new Error("This device does not support location."));
  navigator.geolocation.getCurrentPosition(resolve, (e) => reject(new Error(
    e.code === 1 ? "Location permission denied. Allow location in your browser settings to check in."
      : e.code === 3 ? "Location timed out. Move near a window and try again."
      : "Could not read your location. Try again.")),
  { enableHighAccuracy: true, timeout: 15000, maximumAge: 0 });
});

// friendlier text for the server's mismatch errors
function friendly(msg = "") {
  const m = msg.toLowerCase();
  if (/wi-?fi|bssid|ssid/.test(m)) return "Wi-Fi mismatch: connect to the office Wi-Fi and try again.";
  if (/outside|geofence/.test(m)) return "GPS mismatch: you are outside the allowed office area.";
  if (/device/.test(m)) return "This account is linked to a different device. Ask HR to reset your device.";
  if (/selfie|face|liveness/.test(m)) return "Selfie check failed. Take a clear photo of your face and try again.";
  return msg || "Request failed.";
}

// shrink the selfie to ~640px JPEG so the request stays small
const shrink = (file) => new Promise((resolve, reject) => {
  const img = new Image(); const url = URL.createObjectURL(file);
  img.onload = () => {
    const scale = Math.min(1, 640 / Math.max(img.width, img.height));
    const c = document.createElement("canvas"); c.width = Math.round(img.width * scale); c.height = Math.round(img.height * scale);
    c.getContext("2d").drawImage(img, 0, 0, c.width, c.height); URL.revokeObjectURL(url); resolve(c.toDataURL("image/jpeg", 0.7));
  };
  img.onerror = () => { URL.revokeObjectURL(url); reject(new Error("Could not read the selfie. Try again.")); };
  img.src = url;
});

export default function SecureCheckIn() {
  const { employeeId, ready } = useSession();
  const toast = useToast();
  const [today, setToday] = useState(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [localBreaks, setLocalBreaks] = useState([]); // breaks saved on this device (server has no break API yet)
  const [busy, setBusy] = useState(false);
  const [now, setNow] = useState(() => Date.now());
  const [blocked, setBlocked] = useState(""); // last blocking reason, shown under the buttons
  const posRef = useRef(null);
  const fileRef = useRef(null);

  useEffect(() => {
    if (!ready || !employeeId) return undefined;
    let alive = true;
    (async () => {
      try { const d = await getTodayAttendance(employeeId); if (alive) { setToday(d?.data ?? d ?? null); setLocalBreaks(getLocalBreaks(employeeId)); } }
      catch (e) { if (alive) toast.error(e.message || "Could not load today's attendance."); }
    })();
    return () => { alive = false; };
  }, [ready, employeeId, reloadKey]); // eslint-disable-line react-hooks/exhaustive-deps

  // one timer, 1 tick per second
  useEffect(() => { const id = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(id); }, []);

  const inAt = toMs(today?.checkInTime ?? today?.checkIn);
  const outAt = toMs(today?.checkOutTime ?? today?.checkOut);
  const serverList = Array.isArray(today?.breaks) ? today.breaks : [];
  const list = Array.isArray(today?.breaks) ? serverList : localBreaks; // server wins once it sends "breaks"
  const spans = list.map((b) => [toMs(b.start ?? b.breakStart), toMs(b.end ?? b.breakEnd)]).filter(([s]) => s);
  const openStart = spans.find(([, e]) => !e)?.[0] ?? (today?.onBreak ? toMs(today?.breakStartTime) : null);
  const onBreak = Boolean(openStart) || Boolean(today?.onBreak);
  const closedMs = spans.filter(([, e]) => e).reduce((sum, [s, e]) => sum + Math.max(0, e - s), 0)
    + (spans.length ? 0 : Number(today?.totalBreakMinutes || 0) * 60000);
  const breakMs = closedMs + (openStart ? Math.max(0, now - openStart) : 0);
  const active = inAt ? Math.max(0, (outAt ?? now) - inAt - breakMs) : 0; // frozen while on break
  const state = !inAt ? "out" : outAt ? "done" : "in";

  const fail = (msg) => { setBlocked(msg); toast.error(msg); };

  const run = async (fn, okMsg) => {
    if (busy) return; // blocks double clicks (also prevents overlapping breaks)
    setBusy(true);
    try { const r = await fn(); setBlocked(""); toast.success(okMsg(r)); setReloadKey((k) => k + 1); }
    catch (e) { fail(friendly(e.message)); }
    finally { setBusy(false); }
  };

  // Step 1: all pre-checks, then open the camera
  const begin = async () => {
    setBlocked("");
    const net = checkNetwork(); if (net) return fail(net);
    const dev = checkDeviceBinding(employeeId, today?.boundDeviceId ?? today?.registeredDeviceId); if (dev) return fail(dev);
    if ((await locationPermissionState()) === "denied") return fail("Location permission is blocked. Allow location in your browser settings to check in.");
    try {
      const p = await getPosition();
      if (p.coords.accuracy > MAX_ACCURACY_M) return fail(`GPS signal is weak (accurate to ${Math.round(p.coords.accuracy)} m). Move outdoors or near a window and retry.`);
      posRef.current = p.coords;
      fileRef.current?.click(); // opens the camera
    } catch (e) { fail(e.message); }
  };

  // Step 2: selfie taken -> send everything
  const onSelfie = (e) => {
    const file = e.target.files?.[0]; e.target.value = "";
    const c = posRef.current;
    if (!file || !c) return fail("A selfie is required to check in.");
    run(async () => {
      const selfieImage = await shrink(file);
      await secureCheckIn({ employeeId, latitude: c.latitude, longitude: c.longitude, accuracy: c.accuracy, selfieImage });
      rememberDevice(employeeId); // first successful check-in binds this device
    }, () => `Checked in at ${new Date().toLocaleTimeString()}`);
  };

  const btn = "rounded-xl px-5 py-3 font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50";
  return (
    <section aria-label="Check in" className="rounded-2xl border border-white/10 bg-white/5 p-5">
      <p className="text-sm text-slate-400">Active working hours</p>
      <p className="my-1 font-mono text-4xl font-bold text-slate-100" role="timer" aria-live="off">{hms(active)}</p>
      {onBreak && <p className="text-sm text-amber-300">On break: timer paused</p>}
      <input ref={fileRef} type="file" accept="image/*" capture="user" hidden aria-label="Take a selfie to check in" onChange={onSelfie} />
      <div className="mt-4 flex flex-wrap gap-3">
        {state === "out" && <button type="button" disabled={busy || !ready} onClick={begin} className={`${btn} bg-emerald-500`}>Clock In</button>}
        {state === "in" && (<>
          <button type="button" disabled={busy || onBreak} onClick={() => run(() => startBreak(employeeId), (r) => (r?.local ? "Break started (saved on this device)" : "Break started"))} className={`${btn} bg-amber-500`}>Start Break</button>
          <button type="button" disabled={busy || !onBreak} onClick={() => run(() => endBreak(employeeId), (r) => (r?.local ? "Break ended (saved on this device)" : "Break ended"))} className={`${btn} bg-sky-500`}>End Break</button>
          <button type="button" disabled={busy || onBreak} onClick={() => run(() => checkOut(employeeId), () => `Clocked out at ${new Date().toLocaleTimeString()}`)} className={`${btn} bg-rose-500`}>Clock Out</button>
        </>)}
        {state === "done" && <p className="text-sm text-slate-300">You have clocked out for today.</p>}
      </div>
      {blocked && <p role="alert" className="mt-3 rounded-lg border border-red-500/30 bg-red-500/10 px-3 py-2 text-sm text-red-300">{blocked}</p>}
    </section>
  );
}
