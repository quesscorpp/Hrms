// S-37 .. S-44  API calls for the HR admin screens.
// Every URL is in services/endpoints.js - if Naresh changes a URL, change it there.
import { request, API_URL } from "./api";
import { ENDPOINTS } from "./endpoints";

// true when the backend does not have this API yet (so the page can say so clearly)
export const isNotReady = (err) =>
  /\b(404|405|501)\b|not found|no static resource|method not allowed/i.test(err?.message || "");

const toList = (data, ...keys) => {
  if (Array.isArray(data)) return data;
  for (const k of keys) if (Array.isArray(data?.[k])) return data[k];
  return Array.isArray(data?.content) ? data.content : [];
};

const json = (method, body) => ({ method, body: JSON.stringify(body) });

// ---------- S-38 Add employee (4-step form) ----------
// POST /api/v1/employees
export const createEmployee = (form) =>
  request(ENDPOINTS.createEmployee, json("POST", {
    // Step 1 personal
    firstName: form.firstName.trim(),
    lastName: form.lastName.trim(),
    email: form.email.trim(),
    phone: form.phone.trim(),
    dateOfBirth: form.dateOfBirth || null,
    gender: form.gender || null,
    address: form.address.trim(),
    // Step 2 employment
    // sent only when typed; the backend should generate it when it is missing
    employeeCode: (form.employeeCode || "").trim().toUpperCase() || undefined,
    department: form.department,
    designation: form.designation,
    joiningDate: form.joiningDate || null,
    employmentType: form.employmentType,
    reportingManager: form.reportingManager.trim() || null,
    // Step 3 statutory
    panNumber: form.pan.trim().toUpperCase(),
    aadhaarNumber: form.aadhaar.replace(/\s/g, ""),
    pfNumber: form.pf.trim() || null,
    esiNumber: form.esi.trim() || null,
    uanNumber: form.uan.trim() || null,
    // Step 4 bank
    bankName: form.bankName.trim(),
    accountNumber: form.accountNumber.trim(),
    ifscCode: form.ifsc.trim().toUpperCase(),
    accountHolderName: form.accountHolder.trim(),
    // optional: create the login together with the employee (one transaction)
    ...(form.createLogin
      ? { createLogin: true, role: form.loginRole || "EMPLOYEE", temporaryPassword: form.temporaryPassword }
      : {}),
  }));

// ---------- S-44 Department / Designation master data ----------
const MASTER = {
  departments: { list: ENDPOINTS.departments, one: ENDPOINTS.department },
  designations: { list: ENDPOINTS.designations, one: ENDPOINTS.designation },
};

const normMaster = (x) => ({
  id: x.id,
  name: x.name || x.departmentName || x.designationName || x.title || "",
  code: x.code || "",
  active: x.active !== false && x.status !== "INACTIVE",
});

export const listMaster = async (kind) =>
  toList(await request(MASTER[kind].list), kind).map(normMaster);

export const saveMaster = (kind, item) =>
  item.id
    ? request(MASTER[kind].one(item.id), json("PUT", { name: item.name.trim(), code: item.code.trim() }))
    : request(MASTER[kind].list, json("POST", { name: item.name.trim(), code: item.code.trim() }));

export const deleteMaster = (kind, id) => request(MASTER[kind].one(id), { method: "DELETE" });

// ---------- S-41 Leave policies ----------
const num = (v, d = 0) => (v === null || v === undefined || v === "" ? d : Number(v));

const normPolicy = (p) => ({
  id: p.id,
  name: p.name || p.displayName || p.leaveType || "",
  code: String(p.code || p.leaveType || p.name || "").toUpperCase().replace(/[\s-]+/g, "_"),
  totalDays: num(p.totalDays ?? p.annualQuota ?? p.maxDays ?? p.daysAllowed ?? p.quota),
  carryForward: Boolean(p.carryForward ?? p.carryForwardAllowed),
  maxCarryForward: num(p.maxCarryForwardDays ?? p.maxCarryForward),
  requiresAttachment: Boolean(p.requiresAttachment ?? p.requiresDocument),
  paid: p.paid !== false,
});

const policyBody = (p) => ({
  name: p.name.trim(),
  code: (p.code || p.name).trim().toUpperCase().replace(/[\s-]+/g, "_"),
  totalDays: Number(p.totalDays),
  carryForward: Boolean(p.carryForward),
  maxCarryForwardDays: p.carryForward ? Number(p.maxCarryForward) : 0,
  requiresAttachment: Boolean(p.requiresAttachment),
  paid: Boolean(p.paid),
});

export const listPolicies = async () =>
  toList(await request(ENDPOINTS.leavePolicies), "policies").map(normPolicy);

export const savePolicy = (p) =>
  p.id
    ? request(ENDPOINTS.leavePolicy(p.id), json("PUT", policyBody(p)))
    : request(ENDPOINTS.leavePolicies, json("POST", policyBody(p)));

export const deletePolicy = (id) => request(ENDPOINTS.leavePolicy(id), { method: "DELETE" });

// ---------- S-42 Document upload with progress ----------
// fetch() cannot report upload progress, so this uses XMLHttpRequest.
// onProgress(0..100). Resolves with the JSON answer, rejects with an Error.
export const uploadWithProgress = ({ file, ownerType, ownerName, email, docType }, onProgress) =>
  new Promise((resolve, reject) => {
    const form = new FormData();
    form.append("file", file);
    form.append("ownerType", ownerType);
    form.append("ownerName", ownerName);
    form.append("email", email);
    form.append("docType", docType);

    const xhr = new XMLHttpRequest();
    xhr.open("POST", `${API_URL}${ENDPOINTS.documents}`);
    const token = localStorage.getItem("token");
    if (token) xhr.setRequestHeader("Authorization", `Bearer ${token}`);

    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable) onProgress(Math.round((e.loaded / e.total) * 100));
    };
    xhr.onerror = () => reject(new Error(`Cannot reach the server at ${API_URL}. Is the backend running?`));
    xhr.onload = () => {
      if (xhr.status === 401) return reject(new Error("Session expired. Please log in again."));
      if (xhr.status === 403) return reject(new Error("You do not have permission to do this."));
      if (xhr.status < 200 || xhr.status >= 300) {
        let msg = xhr.responseText || `Request failed (${xhr.status})`;
        try { msg = JSON.parse(xhr.responseText).message || msg; } catch { /* plain text answer */ }
        return reject(new Error(msg));
      }
      try { resolve(JSON.parse(xhr.responseText)); } catch { resolve({}); }
    };
    xhr.send(form);
  });
