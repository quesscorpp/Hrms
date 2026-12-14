"use client";

// S-02  Geofence & Wi-Fi settings (HR Admin / Super Admin)
//  - office GPS point, radius in metres, allowed Wi-Fi names (SSID) and Wi-Fi addresses (BSSID)
//  - switches: enforce geofence / Wi-Fi / liveness selfie / device binding
//  - the page checks the formats first; the backend checks them again and its message is shown
import { useEffect, useState } from "react";
import { MapPin, Save } from "lucide-react";
import MainLayout from "../../components/MainLayout";
import Alert from "../../components/common/Alert";
import { getGeofence, saveGeofence } from "@/services/workflowService";
import { useSession } from "@/services/features/utils/useSession";
import { friendlyError } from "@/services/friendlyError";

const ROLES = ["HR_ADMIN", "SUPER_ADMIN"];
const BSSID = /^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$/;
const field = "mt-1 block w-full rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm text-slate-100";
const toLines = (v) => (Array.isArray(v) ? v.join("\n") : "");
const fromLines = (v) => v.split(/[\n,]+/).map((x) => x.trim()).filter(Boolean);

const SWITCHES = [
  { key: "enforceGeofence", label: "Enforce GPS geofence", hint: "Check-in must be inside the radius." },
  { key: "enforceWifi", label: "Enforce office Wi-Fi", hint: "Check-in must come from an allowed Wi-Fi." },
  { key: "requireLivenessSelfie", label: "Require liveness selfie", hint: "Mobile app takes a live selfie." },
  { key: "requireDeviceBinding", label: "Require device binding", hint: "Each person uses their registered phone." },
];

export default function GeofencePage() {
  const { role, ready } = useSession();
  const [f, setF] = useState({
    latitude: "",
    longitude: "",
    radiusMeters: "",
    ssids: "",
    bssids: "",
    enforceGeofence: true,
    enforceWifi: true,
    requireLivenessSelfie: false,
    requireDeviceBinding: false,
  });
  const [meta, setMeta] = useState({ updatedBy: "", updatedAt: "" });
  const [errors, setErrors] = useState({});
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let alive = true;
    getGeofence()
      .then((d) => {
        if (!alive || !d) return;
        setF((old) => ({
          ...old,
          latitude: d.latitude ?? "",
          longitude: d.longitude ?? "",
          radiusMeters: d.radiusMeters ?? "",
          ssids: toLines(d.ssids),
          bssids: toLines(d.bssids),
          enforceGeofence: d.enforceGeofence ?? old.enforceGeofence,
          enforceWifi: d.enforceWifi ?? old.enforceWifi,
          requireLivenessSelfie: d.requireLivenessSelfie ?? old.requireLivenessSelfie,
          requireDeviceBinding: d.requireDeviceBinding ?? old.requireDeviceBinding,
        }));
        setMeta({ updatedBy: d.updatedBy || "", updatedAt: d.updatedAt || "" });
      })
      .catch((e) => alive && setError(friendlyError(e, "Geofence settings")))
      .finally(() => alive && setLoading(false));
    return () => {
      alive = false;
    };
  }, []);

  const set = (k, v) => setF((o) => ({ ...o, [k]: v }));

  const useMyLocation = () => {
    if (!navigator.geolocation) return setError("This browser cannot read your location.");
    navigator.geolocation.getCurrentPosition(
      (p) => {
        set("latitude", p.coords.latitude.toFixed(6));
        set("longitude", p.coords.longitude.toFixed(6));
      },
      () => setError("Location permission was denied. Type the coordinates instead."),
      { enableHighAccuracy: true, timeout: 10000 }
    );
  };

  const validate = () => {
    const e = {};
    const lat = Number(f.latitude);
    const lng = Number(f.longitude);
    const rad = Number(f.radiusMeters);
    if (f.latitude === "" || Number.isNaN(lat) || lat < -90 || lat > 90) e.latitude = "Latitude must be a number from -90 to 90.";
    if (f.longitude === "" || Number.isNaN(lng) || lng < -180 || lng > 180) e.longitude = "Longitude must be a number from -180 to 180.";
    if (f.radiusMeters === "" || Number.isNaN(rad) || rad <= 0) e.radiusMeters = "Radius must be more than 0 metres.";
    const bad = fromLines(f.bssids).filter((b) => !BSSID.test(b));
    if (bad.length) e.bssids = `Wrong format: ${bad.join(", ")}. Use AA:BB:CC:DD:EE:FF.`;
    return e;
  };

  const save = async (ev) => {
    ev.preventDefault();
    setNotice("");
    setError("");
    const e = validate();
    setErrors(e);
    if (Object.keys(e).length) return;
    setSaving(true);
    try {
      const d = await saveGeofence({
        latitude: Number(f.latitude),
        longitude: Number(f.longitude),
        radiusMeters: Number(f.radiusMeters),
        ssids: fromLines(f.ssids),
        bssids: fromLines(f.bssids).map((b) => b.toUpperCase()),
        enforceGeofence: f.enforceGeofence,
        enforceWifi: f.enforceWifi,
        requireLivenessSelfie: f.requireLivenessSelfie,
        requireDeviceBinding: f.requireDeviceBinding,
      });
      setMeta({ updatedBy: d?.updatedBy || "", updatedAt: d?.updatedAt || "" });
      setNotice("Settings saved.");
    } catch (err) {
      setError(friendlyError(err, "Geofence settings"));
    } finally {
      setSaving(false);
    }
  };

  if (ready && !ROLES.includes(role)) {
    return (
      <MainLayout>
        <Alert type="warning" message="Only HR Admin and Super Admin can change geofence settings." />
      </MainLayout>
    );
  }

  const err = (k) => errors[k] && <span className="mt-1 block text-xs text-red-400">{errors[k]}</span>;

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">Geofence &amp; Wi-Fi</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">Where and on which Wi-Fi people may check in.</p>
      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}
      {notice && <Alert type="success" message={notice} onClose={() => setNotice("")} className="mb-4" />}

      <form onSubmit={save} className="max-w-3xl space-y-5 rounded-2xl border border-white/10 bg-white/[.03] p-5" aria-busy={loading}>
        <div className="grid gap-4 sm:grid-cols-3">
          <label className="text-xs text-slate-400">Office latitude
            <input inputMode="decimal" value={f.latitude} onChange={(e) => set("latitude", e.target.value)} placeholder="17.440081" className={field} />
            {err("latitude")}
          </label>
          <label className="text-xs text-slate-400">Office longitude
            <input inputMode="decimal" value={f.longitude} onChange={(e) => set("longitude", e.target.value)} placeholder="78.348915" className={field} />
            {err("longitude")}
          </label>
          <label className="text-xs text-slate-400">Radius (metres)
            <input inputMode="numeric" value={f.radiusMeters} onChange={(e) => set("radiusMeters", e.target.value)} placeholder="50" className={field} />
            {err("radiusMeters")}
          </label>
        </div>
        <button type="button" onClick={useMyLocation} className="inline-flex items-center gap-1 rounded-full bg-white/10 px-4 py-2 text-sm text-slate-100">
          <MapPin size={14} /> Use my current location
        </button>

        <div className="grid gap-4 sm:grid-cols-2">
          <label className="text-xs text-slate-400">Allowed Wi-Fi names (SSID), one per line
            <textarea rows={4} value={f.ssids} onChange={(e) => set("ssids", e.target.value)} placeholder="Office-WiFi-5G" className={field} />
          </label>
          <label className="text-xs text-slate-400">Allowed Wi-Fi addresses (BSSID), one per line
            <textarea rows={4} value={f.bssids} onChange={(e) => set("bssids", e.target.value)} placeholder="AA:BB:CC:DD:EE:FF" className={field} />
            {err("bssids")}
          </label>
        </div>

        <div className="grid gap-3 sm:grid-cols-2">
          {SWITCHES.map((s) => (
            <label key={s.key} className="flex items-start gap-3 rounded-xl border border-white/10 p-3">
              <input type="checkbox" checked={!!f[s.key]} onChange={(e) => set(s.key, e.target.checked)} className="mt-1" />
              <span>
                <span className="block text-sm font-medium text-slate-100">{s.label}</span>
                <span className="block text-xs text-slate-400">{s.hint}</span>
              </span>
            </label>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-3">
          <button disabled={saving || loading} className="inline-flex items-center gap-1 rounded-full bg-sky-500 px-6 py-2.5 text-sm font-semibold text-white disabled:opacity-50">
            <Save size={15} /> {saving ? "Saving..." : "Save settings"}
          </button>
          {meta.updatedBy && <span className="text-xs text-slate-400">Last saved by {meta.updatedBy} {meta.updatedAt && `on ${meta.updatedAt.replace("T", " ").slice(0, 16)}`}</span>}
        </div>
      </form>
    </MainLayout>
  );
}
