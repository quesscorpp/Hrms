"use client";

// T-42  My Profile: employment info is read-only, emergency contact and bank details can be edited.
import { useEffect, useState } from "react";
import { Lock } from "lucide-react";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import { readSession } from "@/services/features/utils/useSession";
import { getMyProfile, updateMyProfile, isNotReady } from "@/services/essService";

const inputClass =
  "w-full rounded-xl border border-white/10 bg-slate-900/60 px-4 py-2.5 text-sm text-white outline-none placeholder:text-slate-500 focus:border-sky-500";

const mask = (v) => (v && v.length > 4 ? `${"•".repeat(v.length - 4)}${v.slice(-4)}` : v);

function ReadOnly({ label, value }) {
  return (
    <div>
      <p className="text-xs font-semibold uppercase text-slate-500">{label}</p>
      <p className="mt-1 text-sm text-slate-100">{value || "—"}</p>
    </div>
  );
}

export default function ProfilePage() {
  const [empId, setEmpId] = useState("");
  const [p, setP] = useState(null);
  const [form, setForm] = useState(null);
  const [errors, setErrors] = useState({});
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [msg, setMsg] = useState({ type: "", text: "" });
  const [showAcc, setShowAcc] = useState(false);

  useEffect(() => {
    queueMicrotask(async () => {
      const { employeeId } = readSession();
      setEmpId(employeeId);
      try {
        const d = await getMyProfile(employeeId);
        setP(d);
        setForm({
          emergencyName: d.emergencyName, emergencyPhone: d.emergencyPhone,
          bankName: d.bankName, accountNumber: d.accountNumber, ifsc: d.ifsc,
        });
      } catch (err) {
        // only say "not available" when the profile API itself is missing; an
        // "Employee not found" reply means this login has no employee record
        const missingApi = isNotReady(err) && !/employee not found/i.test(err?.message || "");
        setMsg({ type: missingApi ? "warning" : "error", text: missingApi ? "The profile API is not available on the backend yet." : err.message });
      }
      setLoading(false);
    });
  }, []);

  const set = (e) => {
    setForm((f) => ({ ...f, [e.target.name]: e.target.value }));
    setErrors((x) => ({ ...x, [e.target.name]: "" }));
  };

  const validate = () => {
    const e = {};
    if (form.emergencyName.trim().length < 2) e.emergencyName = "Enter the contact name.";
    if (!/^[6-9]\d{9}$/.test(form.emergencyPhone.trim())) e.emergencyPhone = "Enter a 10 digit mobile number.";
    if (form.bankName.trim().length < 2) e.bankName = "Enter the bank name.";
    if (!/^\d{9,18}$/.test(form.accountNumber.trim())) e.accountNumber = "Account number must be 9 to 18 digits.";
    if (!/^[A-Za-z]{4}0[A-Za-z0-9]{6}$/.test(form.ifsc.trim())) e.ifsc = "IFSC looks like SBIN0001234.";
    setErrors(e);
    return Object.keys(e).length === 0;
  };

  const save = async (ev) => {
    ev.preventDefault();
    setMsg({ type: "", text: "" });
    if (!validate()) return;
    setSaving(true);
    try {
      await updateMyProfile(empId, form);
      setMsg({ type: "success", text: "Profile saved." });
    } catch (err) {
      setMsg({ type: isNotReady(err) ? "warning" : "error", text: isNotReady(err) ? "The backend does not allow saving the profile yet." : err.message });
    }
    setSaving(false);
  };

  const field = (name, label, props = {}) => (
    <div>
      <label htmlFor={`pf-${name}`} className="mb-1.5 block text-xs text-slate-400">{label}</label>
      <input id={`pf-${name}`} name={name} value={form[name]} onChange={set} className={inputClass}
        aria-invalid={errors[name] ? true : undefined} aria-describedby={errors[name] ? `pf-${name}-error` : undefined} {...props} />
      {errors[name] && <p id={`pf-${name}-error`} role="alert" className="mt-1.5 text-xs text-red-400">{errors[name]}</p>}
    </div>
  );

  return (
    <MainLayout>
      <div className="mb-6">
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">My Profile</h1>
        <p className="mt-3 text-sm text-slate-400">Update your emergency contact and bank details.</p>
      </div>

      {msg.text && <div className="mb-4"><Alert type={msg.type} message={msg.text} /></div>}
      {loading && <p className="text-sm text-slate-400">Loading...</p>}

      {p && form && (
        <form onSubmit={save} className="space-y-6">
          <section className="rounded-2xl border border-white/10 bg-white/5 p-5">
            <h2 className="mb-4 flex items-center gap-2 font-semibold text-slate-100">Employment details <Lock size={14} className="text-slate-500" /> <span className="text-xs font-normal text-slate-500">read only - contact HR to change</span></h2>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              <ReadOnly label="Employee ID" value={p.code} />
              <ReadOnly label="Name" value={p.name} />
              <ReadOnly label="Email" value={p.email} />
              <ReadOnly label="Phone" value={p.phone} />
              <ReadOnly label="Department" value={p.department} />
              <ReadOnly label="Designation" value={p.designation} />
              <ReadOnly label="Joining date" value={p.joiningDate} />
              <ReadOnly label="Reporting manager" value={p.manager} />
              <ReadOnly label="Status" value={p.status} />
            </div>
          </section>

          <section className="rounded-2xl border border-white/10 bg-white/5 p-5">
            <h2 className="mb-4 font-semibold text-slate-100">Emergency contact</h2>
            <div className="grid gap-4 sm:grid-cols-2">
              {field("emergencyName", "Contact name")}
              {field("emergencyPhone", "Mobile number", { maxLength: 10, inputMode: "numeric" })}
            </div>
          </section>

          <section className="rounded-2xl border border-white/10 bg-white/5 p-5">
            <div className="mb-4 flex items-center justify-between">
              <h2 className="font-semibold text-slate-100">Bank details</h2>
              <button type="button" onClick={() => setShowAcc((s) => !s)} className="text-xs text-sky-400 hover:underline">{showAcc ? "Hide" : "Show"} account number</button>
            </div>
            <div className="grid gap-4 sm:grid-cols-2">
              {field("bankName", "Bank name")}
              {showAcc ? field("accountNumber", "Account number", { inputMode: "numeric" }) : (
                <div>
                  <label className="mb-1.5 block text-xs text-slate-400">Account number</label>
                  <input aria-label="Account number" value={mask(form.accountNumber)} readOnly className={inputClass} />
                </div>
              )}
              {field("ifsc", "IFSC code", { maxLength: 11 })}
            </div>
          </section>

          <div className="flex justify-end">
            <button disabled={saving} className="rounded-full bg-sky-500 px-8 py-2.5 text-sm font-semibold text-white hover:bg-sky-400 disabled:opacity-50">{saving ? "Saving..." : "Save changes"}</button>
          </div>
        </form>
      )}
    </MainLayout>
  );
}
