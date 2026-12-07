"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import Alert from "../Alert.jsx";
import StatusBadge from "../StatusBadge.jsx";
import { useSession } from "../../../../services/features/utils/useSession.js";
import { getEmployees } from "../../../../services/features/employeeService.js";
import { callApi } from "../../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../../services/features/utils/getErrorMessage.js";

// The API does not send department/designation yet, so show "—" until it does.
const text = (v) => (typeof v === "object" && v !== null ? v.name : v) || "—";

export default function EmployeeDirectoryPage() {
  const [employees, setEmployees] = useState([]);
  const [query, setQuery] = useState("");
  const [dept, setDept] = useState(""); // S-37 department filter
  const [statusFilter, setStatusFilter] = useState(""); // S-37 status filter
  const { role } = useSession();
  const canAdd = ["SUPER_ADMIN", "HR_ADMIN"].includes(role);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const loadEmployees = useCallback(async () => {
    setLoading(true);
    setError("");
    const result = await callApi(() => getEmployees());
    if (result.ok) {
      const d = result.data;
      setEmployees(Array.isArray(d) ? d : d?.content ?? []);
    } else if (result.status === 401 || result.status === 403) {
      setError("Access denied. Please login again.");
    } else {
      setError(getErrorMessage(result));
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      loadEmployees();
    });
  }, [loadEmployees]);

  const rows = useMemo(
    () =>
      employees.map((e) => ({
        id: e.id,
        code: e.employeeCode || "—",
        name: `${e.firstName || ""} ${e.lastName || ""}`.trim() || "—",
        email: e.email || "",
        department: text(e.department),
        designation: text(e.designation),
        status: e.status || "—",
      })),
    [employees]
  );

  // options of the two dropdowns come from the loaded employees
  const departments = useMemo(
    () => [...new Set(rows.map((r) => r.department).filter((d) => d !== "—"))].sort(),
    [rows]
  );
  const statuses = useMemo(
    () => [...new Set(rows.map((r) => String(r.status).toUpperCase()).filter((s) => s !== "—"))].sort(),
    [rows]
  );

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return rows.filter((r) => {
      if (dept && r.department !== dept) return false;
      if (statusFilter && String(r.status).toUpperCase() !== statusFilter) return false;
      if (!q) return true;
      return [r.code, r.name, r.email, r.department, r.designation, r.status]
        .join(" ")
        .toLowerCase()
        .includes(q);
    });
  }, [rows, query, dept, statusFilter]);

  const hasFilter = Boolean(query || dept || statusFilter);

  return (
    <div className="rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
      <div className="mb-5 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold text-slate-100">Employee Directory</h1>
          <p className="text-sm text-slate-400">View and manage all employees.</p>
        </div>
        {canAdd && (
          <Link
            href="/employees/new"
            className="rounded-full bg-sky-500 px-5 py-2.5 text-center text-sm font-semibold text-white transition hover:bg-sky-400"
          >
            + Add Employee
          </Link>
        )}
      </div>

      {/* S-37 search + Department + Status filters */}
      <div className="mb-5 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search by ID, name, email..."
          className="w-full rounded-lg border border-white/15 bg-transparent px-3 py-2.5 text-sm outline-none focus:ring-2 focus:ring-sky-500"
        />
        <select
          value={dept}
          onChange={(e) => setDept(e.target.value)}
          className="w-full rounded-lg border border-white/15 bg-transparent px-3 py-2.5 text-sm outline-none focus:ring-2 focus:ring-sky-500"
        >
          <option value="" className="bg-slate-900">All departments</option>
          {departments.map((d) => (
            <option key={d} value={d} className="bg-slate-900">{d}</option>
          ))}
        </select>
        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          className="w-full rounded-lg border border-white/15 bg-transparent px-3 py-2.5 text-sm outline-none focus:ring-2 focus:ring-sky-500"
        >
          <option value="" className="bg-slate-900">All statuses</option>
          {statuses.map((s) => (
            <option key={s} value={s} className="bg-slate-900">{s}</option>
          ))}
        </select>
        {hasFilter && (
          <button
            onClick={() => { setQuery(""); setDept(""); setStatusFilter(""); }}
            className="rounded-lg bg-slate-800 px-4 py-2.5 text-sm hover:bg-white/10"
          >
            Clear filters
          </button>
        )}
      </div>

      <Alert type="error" message={error} />
      {error && (
        <button
          onClick={loadEmployees}
          className="mb-4 rounded-lg bg-slate-800 px-4 py-2 text-sm hover:bg-white/10"
        >
          Try again
        </button>
      )}

      <div className="overflow-x-auto rounded-lg border border-white/10">
        <table className="min-w-full text-left text-sm">
          <thead className="bg-[#0f1a2e] text-xs uppercase text-slate-400">
            <tr>
              <th className="px-4 py-3">Employee ID</th>
              <th className="px-4 py-3">Name</th>
              <th className="px-4 py-3">Department</th>
              <th className="px-4 py-3">Designation</th>
              <th className="px-4 py-3">Status</th>
              <th className="px-4 py-3 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-100">
            {loading && (
              <tr>
                <td colSpan={6} className="px-4 py-10 text-center text-slate-400">
                  Loading employees...
                </td>
              </tr>
            )}

            {!loading && filtered.length === 0 && (
              <tr>
                <td colSpan={6} className="px-4 py-14 text-center">
                  <p className="text-4xl">📭</p>
                  <p className="mt-2 font-semibold text-slate-300">No Employees Found</p>
                  <p className="text-sm text-slate-400">
                    {hasFilter
                      ? "Try a different search word or clear the filters."
                      : error
                      ? "We could not load the list."
                      : "Employees you add will appear here."}
                  </p>
                </td>
              </tr>
            )}

            {!loading &&
              filtered.map((r) => (
                <tr key={r.id} className="hover:bg-white/5">
                  <td className="whitespace-nowrap px-4 py-3 font-medium text-slate-300">
                    {r.code}
                  </td>
                  <td className="px-4 py-3">
                    <p className="font-medium text-slate-100">{r.name}</p>
                    <p className="text-xs text-slate-400">{r.email}</p>
                  </td>
                  <td className="px-4 py-3 text-slate-300">{r.department}</td>
                  <td className="px-4 py-3 text-slate-300">{r.designation}</td>
                  <td className="px-4 py-3">
                    <StatusBadge status={r.status} />
                  </td>
                  <td className="whitespace-nowrap px-4 py-3 text-right">
                    <Link href={`/employees/${r.id}`}
                      className="mr-2 rounded-lg bg-sky-500/10 px-3 py-1.5 text-xs font-medium text-sky-300 hover:bg-sky-500/15"
                    >
                      View
                    </Link>
                    <Link href={`/employees/${r.id}/edit`}
                      className="rounded-lg bg-slate-800 px-3 py-1.5 text-xs font-medium text-slate-300 hover:bg-white/10"
                    >
                      Edit
                    </Link>
                    <Link href={`/employees/${r.id}/documents`}
  className="ml-2 rounded-lg bg-green-500/10 px-3 py-1.5 text-xs font-medium text-green-300 hover:bg-green-500/20"
>
  Docs
</Link>
                  </td>
                </tr>
              ))}
          </tbody>
        </table>
      </div>

      {!loading && filtered.length > 0 && (
        <p className="mt-3 text-xs text-slate-400">
          Showing {filtered.length} of {rows.length} employees
        </p>
      )}
    </div>
  );
}