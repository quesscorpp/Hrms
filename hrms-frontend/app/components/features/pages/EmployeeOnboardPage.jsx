"use client";

// S-38  Add Employee - 4 step onboarding form:
//   1 Personal   2 Employment   3 Statutory   4 Bank
// Each step is checked before "Next". Save = POST /api/v1/employees.
// If Naresh has not built that API yet the page shows a clear "API not ready" message.

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import { Check } from "lucide-react";
import Alert from "../Alert.jsx";
import { useSession } from "../../../../services/features/utils/useSession.js";
import { createEmployee, listMaster, isNotReady } from "../../../../services/hrAdminService.js";

const STEPS = ["Personal", "Employment", "Statutory", "Bank"];

const EMPTY = {
  firstName: "", lastName: "", email: "", phone: "", dateOfBirth: "", gender: "", address: "",
  employeeCode: "", department: "", designation: "", joiningDate: "", employmentType: "FULL_TIME", reportingManager: "",
  pan: "", aadhaar: "", pf: "", esi: "", uan: "",
  bankName: "", accountNumber: "", ifsc: "", accountHolder: "",
  // optional login created together with the employee (backend: createLogin, role, temporaryPassword)
  createLogin: false, loginRole: "EMPLOYEE", temporaryPassword: "",
};

const LOGIN_ROLES = [
  { value: "EMPLOYEE", label: "Employee" },
  { value: "MANAGER", label: "Manager" },
  { value: "HR_ADMIN", label: "HR Admin" },
  { value: "FINANCE_ADMIN", label: "Finance Admin" },
];

const inputClass =
  "w-full rounded-xl border border-white/10 bg-slate-900/60 px-4 py-2.5 text-sm text-white outline-none placeholder:text-slate-500 focus:border-sky-500";

// returns { fieldName: "message" } for the fields of ONE step
// compare names ignoring case and extra spaces
const normName = (s) => String(s || "").trim().replace(/\s+/g, " ").toLowerCase();

const validateStep = (step, f) => {
  const e = {};
  if (step === 0) {
    if (f.firstName.trim().length < 2) e.firstName = "Enter the first name.";
    if (!f.lastName.trim()) e.lastName = "Enter the last name.";
    if (!/^\S+@\S+\.\S+$/.test(f.email.trim())) e.email = "Enter a valid email.";
    if (!/^[6-9]\d{9}$/.test(f.phone.trim())) e.phone = "Enter a 10 digit mobile number.";
    if (!f.dateOfBirth) e.dateOfBirth = "Choose the date of birth.";
    else if (new Date(f.dateOfBirth) > new Date(Date.now() - 18 * 365.25 * 864e5))
      e.dateOfBirth = "Employee must be at least 18 years old.";
    if (!f.gender) e.gender = "Choose the gender.";
  }
  if (step === 1) {
    if (!f.department) e.department = "Choose the department.";
    if (!f.designation) e.designation = "Choose the designation.";
    if (!f.joiningDate) e.joiningDate = "Choose the joining date.";
    // every employee must have a manager, so the Manager Portal can route leave approvals
    if (!f.reportingManager.trim()) e.reportingManager = "Enter the reporting manager (email, employee code or full name).";
    const code = (f.employeeCode || "").trim();
    if (code && !/^[A-Za-z0-9-]{3,20}$/.test(code))
      e.employeeCode = "Use 3 to 20 letters, numbers or dashes, for example EMP013.";
  }
  if (step === 2) {
    if (!/^[A-Za-z]{5}\d{4}[A-Za-z]$/.test(f.pan.trim())) e.pan = "PAN looks like ABCDE1234F.";
    if (!/^\d{12}$/.test(f.aadhaar.replace(/\s/g, ""))) e.aadhaar = "Aadhaar must be 12 digits.";
    if (f.uan && !/^\d{12}$/.test(f.uan.trim())) e.uan = "UAN must be 12 digits.";
  }
  if (step === 3) {
    if (f.bankName.trim().length < 2) e.bankName = "Enter the bank name.";
    if (f.accountHolder.trim().length < 2) e.accountHolder = "Enter the account holder name.";
    else if (normName(f.accountHolder) !== normName(`${f.firstName} ${f.lastName}`))
      e.accountHolder = `Account holder name must match the employee name (${f.firstName.trim()} ${f.lastName.trim()}).`;
    if (!/^\d{9,18}$/.test(f.accountNumber.trim())) e.accountNumber = "Account number must be 9 to 18 digits.";
    if (!/^[A-Za-z]{4}0[A-Za-z0-9]{6}$/.test(f.ifsc.trim())) e.ifsc = "IFSC looks like SBIN0001234.";
    if (f.createLogin && f.temporaryPassword.length < 8) e.temporaryPassword = "Temporary password must be at least 8 characters.";
  }
  return e;
};

function Field({ label, error, children }) {
  return (
    <div>
      <label className="mb-1.5 block text-xs text-slate-400">{label}</label>
      {children}
      {error && <p className="mt-1.5 text-xs text-red-400">{error}</p>}
    </div>
  );
}

export default function EmployeeOnboardPage() {
  const router = useRouter();
  const { role, ready } = useSession();
  const [step, setStep] = useState(0);
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState({ type: "", text: "" });
  const [departments, setDepartments] = useState([]);
  const [designations, setDesignations] = useState([]);

  const allowed = ["SUPER_ADMIN", "HR_ADMIN"].includes(role);

  // dropdown options from the master data (S-44). If the API is missing, the fields become plain text boxes.
  useEffect(() => {
    queueMicrotask(async () => {
      const [d, g] = await Promise.allSettled([listMaster("departments"), listMaster("designations")]);
      if (d.status === "fulfilled") setDepartments(d.value);
      if (g.status === "fulfilled") setDesignations(g.value);
    });
  }, []);

  const set = (e) => {
    const { name, value, type, checked } = e.target;
    setForm((p) => ({ ...p, [name]: type === "checkbox" ? checked : value }));
    setErrors((p) => ({ ...p, [name]: "" }));
  };

  const next = () => {
    const e = validateStep(step, form);
    setErrors(e);
    if (Object.keys(e).length === 0) setStep((s) => s + 1);
  };

  const submit = async () => {
    // check every step again, jump back to the first wrong one
    for (let i = 0; i < STEPS.length; i++) {
      const e = validateStep(i, form);
      if (Object.keys(e).length) {
        setStep(i);
        setErrors(e);
        return;
      }
    }
    setSaving(true);
    setMessage({ type: "", text: "" });
    try {
      await createEmployee(form);
      setMessage({
        type: "success",
        text: form.createLogin
          ? "Employee and login created. Share the email and temporary password with the employee. Opening the directory..."
          : "Employee created. Opening the directory...",
      });
      setTimeout(() => router.push("/employees"), 1200);
    } catch (err) {
      setMessage({
        type: isNotReady(err) ? "warning" : "error",
        text: isNotReady(err)
          ? "The backend does not have the Create Employee API yet (POST /api/v1/employees). Your form is fine - ask Naresh to enable it."
          : err.message || "Could not save the employee.",
      });
      setSaving(false);
    }
  };

  if (!ready) return null;
  if (!allowed)
    return <Alert type="error" message="Only Super Admin and HR Admin can add employees." />;

  const text = (name, label, props = {}) => (
    <Field label={label} error={errors[name]}>
      <input aria-label={label} name={name} value={form[name]} onChange={set} className={inputClass} {...props} />
    </Field>
  );

  // dropdown when the master list exists, plain text otherwise
  const pick = (name, label, list) =>
    list.length ? (
      <Field label={label} error={errors[name]}>
        <select aria-label={label} name={name} value={form[name]} onChange={set} className={inputClass}>
          <option value="" className="bg-slate-900">Select</option>
          {list.map((x) => (
            <option key={x.id ?? x.name} value={x.name} className="bg-slate-900">{x.name}</option>
          ))}
        </select>
      </Field>
    ) : (
      text(name, label, { placeholder: `Type the ${label.toLowerCase()}` })
    );

  return (
    <div className="mx-auto max-w-3xl rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
      <div className="mb-5 flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold text-slate-100">Add Employee</h1>
          <p className="text-sm text-slate-400">Step {step + 1} of {STEPS.length}: {STEPS[step]}</p>
        </div>
        <Link href="/employees" className="text-sm text-slate-400 hover:text-white">Cancel</Link>
      </div>

      {/* step indicator */}
      <ol className="mb-6 flex items-center gap-2">
        {STEPS.map((s, i) => (
          <li key={s} className="flex flex-1 items-center gap-2">
            <span
              className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-xs font-semibold ${
                i < step ? "bg-green-500 text-white" : i === step ? "bg-sky-500 text-white" : "bg-slate-700/50 text-slate-400"
              }`}
            >
              {i < step ? <Check size={14} /> : i + 1}
            </span>
            <span className={`hidden text-xs sm:block ${i === step ? "text-slate-100" : "text-slate-500"}`}>{s}</span>
            {i < STEPS.length - 1 && <span className="h-px flex-1 bg-white/10" />}
          </li>
        ))}
      </ol>

      {message.text && <div className="mb-4"><Alert type={message.type} message={message.text} /></div>}

      <div className="grid gap-4 sm:grid-cols-2">
        {step === 0 && (
          <>
            {text("firstName", "First name")}
            {text("lastName", "Last name")}
            {text("email", "Email", { type: "email" })}
            {text("phone", "Mobile number", { maxLength: 10, inputMode: "numeric" })}
            {text("dateOfBirth", "Date of birth", { type: "date" })}
            <Field label="Gender" error={errors.gender}>
              <select aria-label="Gender" name="gender" value={form.gender} onChange={set} className={inputClass}>
                <option value="" className="bg-slate-900">Select</option>
                <option value="FEMALE" className="bg-slate-900">Female</option>
                <option value="MALE" className="bg-slate-900">Male</option>
                <option value="OTHER" className="bg-slate-900">Other</option>
              </select>
            </Field>
            <div className="sm:col-span-2">{text("address", "Address (optional)")}</div>
          </>
        )}

        {step === 1 && (
          <>
            {pick("department", "Department", departments)}
            {pick("designation", "Designation", designations)}
            {text("joiningDate", "Joining date", { type: "date" })}
            {text("employeeCode", "Employee ID (optional - the system generates EMP001, EMP002 ... if empty)", { placeholder: "Leave empty", maxLength: 20 })}
            <Field label="Employment type">
              <select aria-label="Employment type" name="employmentType" value={form.employmentType} onChange={set} className={inputClass}>
                <option value="FULL_TIME" className="bg-slate-900">Full time</option>
                <option value="PART_TIME" className="bg-slate-900">Part time</option>
                <option value="CONTRACT" className="bg-slate-900">Contract</option>
                <option value="INTERN" className="bg-slate-900">Intern</option>
              </select>
            </Field>
            <div className="sm:col-span-2">{text("reportingManager", "Reporting manager", { placeholder: "Manager's email, employee code or full name" })}</div>
          </>
        )}

        {step === 2 && (
          <>
            {text("pan", "PAN number", { maxLength: 10, placeholder: "ABCDE1234F" })}
            {text("aadhaar", "Aadhaar number", { maxLength: 14, inputMode: "numeric" })}
            {text("pf", "PF number (optional)")}
            {text("esi", "ESI number (optional)")}
            {text("uan", "UAN (optional)", { maxLength: 12, inputMode: "numeric" })}
          </>
        )}

        {step === 3 && (
          <>
            {text("bankName", "Bank name")}
            {text("accountHolder", "Account holder name")}
            {text("accountNumber", "Account number", { inputMode: "numeric" })}
            {text("ifsc", "IFSC code", { maxLength: 11, placeholder: "SBIN0001234" })}

            {/* optional: create the login now so the employee can sign in (no separate Add User step) */}
            <div className="rounded-xl border border-white/10 bg-white/5 p-4 sm:col-span-2">
              <label className="flex items-center gap-2 text-sm text-slate-100">
                <input type="checkbox" name="createLogin" checked={form.createLogin} onChange={set} />
                Also create a login for this employee (uses the email from step 1)
              </label>
              {form.createLogin && (
                <div className="mt-4 grid gap-4 sm:grid-cols-2">
                  <Field label="Login role">
                    <select aria-label="Login role" name="loginRole" value={form.loginRole} onChange={set} className={inputClass}>
                      {LOGIN_ROLES.map((r) => (
                        <option key={r.value} value={r.value} className="bg-slate-900">{r.label}</option>
                      ))}
                    </select>
                  </Field>
                  {text("temporaryPassword", "Temporary password", { type: "password", autoComplete: "new-password" })}
                </div>
              )}
            </div>
          </>
        )}
      </div>

      <div className="mt-6 flex justify-between">
        <button
          onClick={() => { setErrors({}); setStep((s) => s - 1); }}
          disabled={step === 0 || saving}
          className="rounded-full bg-slate-700/40 px-5 py-2.5 text-sm font-medium text-slate-300 transition hover:bg-slate-700/70 disabled:opacity-30"
        >
          Back
        </button>
        {step < STEPS.length - 1 ? (
          <button onClick={next} className="rounded-full bg-sky-500 px-6 py-2.5 text-sm font-semibold text-white hover:bg-sky-400">
            Next
          </button>
        ) : (
          <button onClick={submit} disabled={saving} className="rounded-full bg-green-500 px-6 py-2.5 text-sm font-semibold text-white hover:bg-green-400 disabled:opacity-50">
            {saving ? "Saving..." : "Save employee"}
          </button>
        )}
      </div>
    </div>
  );
}
