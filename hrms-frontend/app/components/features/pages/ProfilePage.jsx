"use client";

import { useEffect, useState } from "react";
import InputField from "../InputField.jsx";
import Alert from "../Alert.jsx";
import { getEmployeeById, updateEmployee } from "../../../../services/features/employeeService.js";
import { callApi } from "../../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../../services/features/utils/getErrorMessage.js";
import { useSession } from "../../../../services/features/utils/useSession.js";

const text = (v) => (typeof v === "object" && v !== null ? v.name : v) || "—";
const EDITABLE = ["emergencyContactName", "emergencyContactPhone", "bankName", "bankAccountNumber", "ifscCode"];

export default function ProfilePage() {
  const { employeeId, ready } = useSession();
  const [emp, setEmp] = useState(null);
  const [form, setForm] = useState(Object.fromEntries(EDITABLE.map((k) => [k, ""])));
  const [errors, setErrors] = useState({});
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [alert, setAlert] = useState({ type: "", message: "" });

  useEffect(() => {
    if (!ready) return;
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(async () => {
      if (!employeeId) { setLoading(false); return; }
      const r = await callApi(() => getEmployeeById(employeeId));
      if (r.ok) {
        setEmp(r.data);
        setForm(Object.fromEntries(EDITABLE.map((k) => [k, r.data[k] || ""])));
      } else setAlert({ type: "error", message: getErrorMessage(r) });
      setLoading(false);
    });
  }, [ready, employeeId]);

  const change = (e) => setForm({ ...form, [e.target.name]: e.target.value });

  const validate = () => {
    const e = {};
    if (!form.emergencyContactName.trim()) e.emergencyContactName = "Enter a contact name";
    if (!/^\d{10}$/.test(form.emergencyContactPhone)) e.emergencyContactPhone = "Phone must be 10 digits";
    if (!form.bankName.trim()) e.bankName = "Enter the bank name";
    if (!/^\d{9,18}$/.test(form.bankAccountNumber)) e.bankAccountNumber = "Account number must be 9 to 18 digits";
    if (!/^[A-Za-z]{4}0[A-Za-z0-9]{6}$/.test(form.ifscCode)) e.ifscCode = "IFSC format: SBIN0001234";
    setErrors(e);
    return !Object.keys(e).length;
  };

  const save = async (e) => {
    e.preventDefault();
    setAlert({ type: "", message: "" });
    if (!validate()) return;
    setSaving(true);
    // existing required fields are sent back unchanged, only the 5 editable ones change
    const r = await callApi(() =>
      updateEmployee(employeeId, {
        firstName: emp.firstName, lastName: emp.lastName, email: emp.email, phone: emp.phone, status: emp.status,
        emergencyContactName: form.emergencyContactName.trim(),
        emergencyContactPhone: form.emergencyContactPhone.trim(),
        bankName: form.bankName.trim(),
        bankAccountNumber: form.bankAccountNumber.trim(),
        ifscCode: form.ifscCode.trim().toUpperCase(),
      })
    );
    setSaving(false);
    setAlert(r.ok ? { type: "success", message: "Profile updated" } : { type: "error", message: getErrorMessage(r) });
  };

  const ro = (label, value) => (
    <InputField label={label} name={label} value={value} readOnly disabled onChange={() => {}} />
  );

  if (loading) return <p className="text-slate-400">Loading your profile...</p>;
  if (!employeeId)
    return <p className="rounded-xl bg-yellow-500/10 p-4 text-sm text-yellow-300">Your account is not linked to an employee ID yet. Ask HR to link it.</p>;
  if (!emp) return <Alert type="error" message={alert.message || "Could not load your profile."} />;

  return (
    <form onSubmit={save} noValidate className="mx-auto max-w-4xl space-y-6">
      <Alert type={alert.type || "error"} message={alert.message} />

      <section className="rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
        <h2 className="mb-1 text-lg font-semibold text-slate-100">Employment details</h2>
        <p className="mb-4 text-sm text-slate-400">Only HR can change these.</p>
        <div className="grid gap-4 sm:grid-cols-2">
          {ro("Employee ID", emp.employeeCode || String(emp.id))}
          {ro("Name", `${emp.firstName || ""} ${emp.lastName || ""}`.trim())}
          {ro("Email", emp.email || "—")}
          {ro("Department", text(emp.department))}
          {ro("Designation", text(emp.designation))}
          {ro("Joining date", emp.joiningDate || "—")}
        </div>
      </section>

      <section className="rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
        <h2 className="mb-4 text-lg font-semibold text-slate-100">Emergency contact</h2>
        <div className="grid gap-4 sm:grid-cols-2">
          <InputField label="Contact name" name="emergencyContactName" value={form.emergencyContactName} onChange={change} error={errors.emergencyContactName} />
          <InputField label="Contact phone" name="emergencyContactPhone" value={form.emergencyContactPhone} onChange={change} error={errors.emergencyContactPhone} />
        </div>
      </section>

      <section className="rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
        <h2 className="mb-4 text-lg font-semibold text-slate-100">Bank details</h2>
        <div className="grid gap-4 sm:grid-cols-2">
          <InputField label="Bank name" name="bankName" value={form.bankName} onChange={change} error={errors.bankName} />
          <InputField label="Account number" name="bankAccountNumber" value={form.bankAccountNumber} onChange={change} error={errors.bankAccountNumber} />
          <InputField label="IFSC code" name="ifscCode" value={form.ifscCode} onChange={change} error={errors.ifscCode} />
        </div>
      </section>

      <button disabled={saving} className="rounded-xl bg-sky-500 px-6 py-2.5 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50">
        {saving ? "Saving..." : "Save changes"}
      </button>
    </form>
  );
}