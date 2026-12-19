"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import Alert from "../Alert.jsx";
import ExportOptionsModal from "../../ExportOptionsModal";
import StatusBadge from "../StatusBadge.jsx";
import Avatar from "../../common/Avatar";
import { Inbox } from "lucide-react";
import { useSession } from "../../../../services/features/utils/useSession.js";
import { getEmployeesPage, deleteEmployee, deactivateEmployee } from "../../../../services/features/employeeService.js";
import { request } from "../../../../services/api.js";
import { ENDPOINTS } from "../../../../services/endpoints.js";
import { callApi } from "../../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../../services/features/utils/getErrorMessage.js";

// The API does not send department/designation yet, so show "—" until it does.
const text = (v) => (typeof v === "object" && v !== null ? v.name : v) || "—";

const PAGE_SIZE = 20; // S-03: rows per page (the backend sends only this many)

// S-01: sort a copy of the rows (the original list is never changed)
const sortRows = (list, sort) => {
  const copy = [...list].sort((a, b) =>
    String(a[sort.key] ?? "").localeCompare(String(b[sort.key] ?? ""), undefined, { numeric: true, sensitivity: "base" })
  );
  return sort.dir === "desc" ? copy.reverse() : copy;
};

export default function EmployeeDirectoryPage() {
  const [employees, setEmployees] = useState([]);
  const [query, setQuery] = useState("");
  const [dept, setDept] = useState(""); // S-37 department filter
  const [statusFilter, setStatusFilter] = useState(""); // S-37 status filter
  // S-01: paging + sorting (page is reset inside the change handlers, no effect needed)
  const [serverPaged, setServerPaged] = useState(false); // true when the backend sends { content, totalElements }
  const [serverTotal, setServerTotal] = useState(0);
  const [serverPages, setServerPages] = useState(1);
  const [deptList, setDeptList] = useState([]); // [{ id, name }] for the department dropdown
  const [search, setSearch] = useState(""); // query, delayed 350 ms so we do not call the API on every key
  const [page, setPage] = useState(1);
  const [exportOpen, setExportOpen] = useState(false); // S-08 export modal
  const [exportRows, setExportRows] = useState([]);
  const [sort, setSort] = useState({ key: "name", dir: "asc" });
  const { role } = useSession();
  const canAdd = ["SUPER_ADMIN", "HR_ADMIN"].includes(role);
  const canDelete = role === "SUPER_ADMIN"; // only Super Admin may delete an employee
  const [notice, setNotice] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const loadEmployees = useCallback(async () => {
    setLoading(true);
    setError("");
    // S-03: ask for ONE page; the backend does search/filter/paging, so 1000+ employees stay fast
    const result = await callApi(() =>
      getEmployeesPage({ page: page - 1, size: PAGE_SIZE, search, departmentId: dept, status: statusFilter })
    );
    if (result.ok) {
      const d = result.data;
      if (Array.isArray(d)) {
        setServerPaged(false); // old backend: plain list, the page filters it itself
        setEmployees(d);
      } else {
        setServerPaged(true);
        setServerTotal(d?.totalElements ?? 0);
        setServerPages(d?.totalPages ?? 1);
        setEmployees(d?.content ?? []);
      }
    } else if (result.status === 401 || result.status === 403) {
      setError("Access denied. Please login again.");
    } else {
      setError(getErrorMessage(result));
    }
    setLoading(false);
  }, [page, search, dept, statusFilter]);

  // ----- Delete (Super Admin only) -----
  const handleDelete = async (r) => {
    if (!window.confirm(`Delete ${r.name} (${r.code})? This cannot be undone.`)) return;
    setError("");
    setNotice("");
    const result = await callApi(() => deleteEmployee(r.id));
    if (result.ok) {
      setNotice(`${r.name} was deleted together with the linked login.`);
      loadEmployees();
    } else if (result.status === 409) {
      // the backend refuses when the employee has history or direct reports: offer Deactivate instead
      setError(`${getErrorMessage(result)} You can use Deactivate instead.`);
    } else {
      // 400 (cannot delete yourself), 403, 404 ... the backend sends the reason
      setError(getErrorMessage(result));
    }
  };

  // ----- Deactivate (HR Admin / Super Admin): marks INACTIVE and blocks the login -----
  const handleDeactivate = async (r) => {
    if (!window.confirm(`Deactivate ${r.name} (${r.code})? Their login will be blocked.`)) return;
    setError("");
    setNotice("");
    const result = await callApi(() => deactivateEmployee(r.id));
    if (result.ok) {
      setNotice(`${r.name} was deactivated and the login is blocked.`);
      loadEmployees();
    } else {
      setError(getErrorMessage(result));
    }
  };

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      loadEmployees();
    });
  }, [loadEmployees]);

  // delay the typed search by 350 ms
  useEffect(() => {
    const t = setTimeout(() => {
      setSearch((old) => (old === query.trim() ? old : query.trim()));
    }, 350);
    return () => clearTimeout(t);
  }, [query]);

  // department list (id + name) for the dropdown
  useEffect(() => {
    request(ENDPOINTS.departments)
      .then((d) => setDeptList((Array.isArray(d) ? d : d?.content ?? []).map((x) => ({ id: x.id, name: x.name }))))
      .catch(() => {});
  }, []);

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
    () =>
      serverPaged
        ? deptList.map((d) => ({ value: String(d.id), label: d.name }))
        : [...new Set(rows.map((r) => r.department).filter((d) => d !== "—"))].sort().map((d) => ({ value: d, label: d })),
    [rows, serverPaged, deptList]
  );
  const statuses = useMemo(
    () =>
      serverPaged
        ? ["ACTIVE", "INACTIVE", "TERMINATED"]
        : [...new Set(rows.map((r) => String(r.status).toUpperCase()).filter((s) => s !== "—"))].sort(),
    [rows, serverPaged]
  );

  const filtered = useMemo(() => {
    if (serverPaged) return rows; // the backend already filtered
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
  }, [rows, query, dept, statusFilter, serverPaged]);

  const hasFilter = Boolean(query || dept || statusFilter);

  // Export = every employee that matches the filters, not only the 20 on screen
  const openExport = async () => {
    setError("");
    if (!serverPaged) {
      setExportRows(sorted);
      return setExportOpen(true);
    }
    const all = [];
    for (let p = 0; p < 20; p += 1) {
      const res = await callApi(() => getEmployeesPage({ page: p, size: 500, search, departmentId: dept, status: statusFilter }));
      if (!res.ok) return setError(getErrorMessage(res));
      all.push(...(res.data?.content ?? []));
      if (p + 1 >= (res.data?.totalPages ?? 1)) break;
    }
    setExportRows(
      all.map((e) => ({
        id: e.id,
        code: e.employeeCode || "—",
        name: `${e.firstName || ""} ${e.lastName || ""}`.trim() || "—",
        email: e.email || "",
        department: text(e.department),
        designation: text(e.designation),
        status: e.status || "—",
      }))
    );
    setExportOpen(true);
  };

  // S-01: sort, then show one page of PAGE_SIZE rows
  const sorted = sortRows(filtered, sort);
  const totalPages = serverPaged ? Math.max(1, serverPages) : Math.max(1, Math.ceil(sorted.length / PAGE_SIZE));
  const safePage = Math.min(page, totalPages);
  const pageRows = serverPaged ? sorted : sorted.slice((safePage - 1) * PAGE_SIZE, safePage * PAGE_SIZE);
  const totalCount = serverPaged ? serverTotal : sorted.length;
  const toggleSort = (key) => {
    setSort((s) => (s.key === key ? { key, dir: s.dir === "asc" ? "desc" : "asc" } : { key, dir: "asc" }));
    setPage(1);
  };
  const arrow = (key) => (sort.key === key ? (sort.dir === "asc" ? " ▲" : " ▼") : "");

  return (
    <div className="rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
      <div className="mb-5 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold text-slate-100">Employee Directory</h1>
          <p className="text-sm text-slate-400">View and manage all employees.</p>
        </div>
        <div className="flex flex-wrap gap-2">
        <button
          type="button"
          onClick={openExport}
          disabled={sorted.length === 0}
          className="rounded-full bg-white/10 px-5 py-2.5 text-center text-sm font-semibold text-slate-100 transition hover:bg-white/20 disabled:opacity-40"
        >
          Export
        </button>
        {canAdd && (
          <Link
            href="/employees/new"
            className="rounded-full bg-sky-500 px-5 py-2.5 text-center text-sm font-semibold text-white transition hover:bg-sky-400"
          >
            + Add Employee
          </Link>
        )}
        </div>
      </div>

      {/* S-37 search + Department + Status filters */}
      <div className="mb-5 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <input
          type="text"
          value={query}
          onChange={(e) => { setQuery(e.target.value); setPage(1); }}
          placeholder="Search by ID, name, email..."
          aria-label="Search employees by ID, name or email"
          className="w-full rounded-lg border border-white/15 bg-transparent px-3 py-2.5 text-sm outline-none focus:ring-2 focus:ring-sky-500"
        />
        <select
          value={dept}
          aria-label="Filter by department"
          onChange={(e) => { setDept(e.target.value); setPage(1); }}
          className="w-full rounded-lg border border-white/15 bg-transparent px-3 py-2.5 text-sm outline-none focus:ring-2 focus:ring-sky-500"
        >
          <option value="" className="bg-slate-900">All departments</option>
          {departments.map((d) => (
            <option key={d.value} value={d.value} className="bg-slate-900">{d.label}</option>
          ))}
        </select>
        <select
          value={statusFilter}
          aria-label="Filter by status"
          onChange={(e) => { setStatusFilter(e.target.value); setPage(1); }}
          className="w-full rounded-lg border border-white/15 bg-transparent px-3 py-2.5 text-sm outline-none focus:ring-2 focus:ring-sky-500"
        >
          <option value="" className="bg-slate-900">All statuses</option>
          {statuses.map((s) => (
            <option key={s} value={s} className="bg-slate-900">{s}</option>
          ))}
        </select>
        {hasFilter && (
          <button
            onClick={() => { setQuery(""); setDept(""); setStatusFilter(""); setPage(1); }}
            className="rounded-lg bg-slate-800 px-4 py-2.5 text-sm hover:bg-white/10"
          >
            Clear filters
          </button>
        )}
      </div>

      <Alert type="error" message={error} onRetry={loadEmployees} />
      <Alert type="success" message={notice} />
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
              {/* S-01: click a heading to sort */}
              <th className="cursor-pointer select-none px-4 py-3" onClick={() => toggleSort("code")}>Employee ID{arrow("code")}</th>
              <th className="cursor-pointer select-none px-4 py-3" onClick={() => toggleSort("name")}>Name{arrow("name")}</th>
              <th className="cursor-pointer select-none px-4 py-3" onClick={() => toggleSort("department")}>Department{arrow("department")}</th>
              <th className="cursor-pointer select-none px-4 py-3" onClick={() => toggleSort("designation")}>Designation{arrow("designation")}</th>
              <th className="cursor-pointer select-none px-4 py-3" onClick={() => toggleSort("status")}>Status{arrow("status")}</th>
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
                  <span className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-sky-500/10 text-sky-400"><Inbox size={26} /></span>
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
              pageRows.map((r) => (
                <tr key={r.id} className="hover:bg-white/5">
                  <td className="whitespace-nowrap px-4 py-3 font-medium text-slate-300">
                    {r.code}
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex items-center gap-3">
                      <Avatar name={r.name} />
                      <div className="min-w-0">
                        <p className="truncate font-medium text-slate-100">{r.name}</p>
                        <p className="truncate text-xs text-slate-400">{r.email}</p>
                      </div>
                    </div>
                  </td>
                  <td className="px-4 py-3 text-slate-300">{r.department}</td>
                  <td className="px-4 py-3 text-slate-300">{r.designation}</td>
                  <td className="px-4 py-3">
                    <StatusBadge status={r.status} />
                  </td>
                  <td className="px-4 py-3">
                    {/* all buttons stay on ONE line, same size */}
                    <div className="flex items-center justify-end gap-2 whitespace-nowrap">
                      <Link href={`/employees/${r.id}`}
                        className="rounded-lg bg-sky-500/10 px-2.5 py-1.5 text-xs font-medium text-sky-300 hover:bg-sky-500/15">
                        View
                      </Link>
                      <Link href={`/employees/${r.id}/edit`}
                        className="rounded-lg bg-slate-800 px-2.5 py-1.5 text-xs font-medium text-slate-300 hover:bg-white/10">
                        Edit
                      </Link>
                      <Link href={`/employees/${r.id}/documents`}
                        className="rounded-lg bg-green-500/10 px-2.5 py-1.5 text-xs font-medium text-green-300 hover:bg-green-500/20">
                        Docs
                      </Link>
                      {canAdd && String(r.status).toUpperCase() === "ACTIVE" && (
                        <button type="button" onClick={() => handleDeactivate(r)}
                          className="rounded-lg bg-yellow-500/10 px-2.5 py-1.5 text-xs font-medium text-yellow-300 hover:bg-yellow-500/20">
                          Deactivate
                        </button>
                      )}
                      {canDelete && (
                        <button type="button" onClick={() => handleDelete(r)}
                          className="rounded-lg bg-red-500/10 px-2.5 py-1.5 text-xs font-medium text-red-300 hover:bg-red-500/20">
                          Delete
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
          </tbody>
        </table>
      </div>

      {!loading && filtered.length > 0 && (
        <div className="mt-3 flex flex-wrap items-center justify-between gap-3 text-xs text-slate-400">
          <p>
            Showing {(safePage - 1) * PAGE_SIZE + 1}-{(safePage - 1) * PAGE_SIZE + pageRows.length} of {totalCount} employees
          </p>
          <div className="flex items-center gap-2">
            <button type="button" disabled={safePage <= 1} onClick={() => setPage(safePage - 1)}
              className="rounded-lg bg-slate-800 px-3 py-1.5 hover:bg-white/10 disabled:opacity-40">Previous</button>
            <span>Page {safePage} of {totalPages}</span>
            <button type="button" disabled={safePage >= totalPages} onClick={() => setPage(safePage + 1)}
              className="rounded-lg bg-slate-800 px-3 py-1.5 hover:bg-white/10 disabled:opacity-40">Next</button>
          </div>
        </div>
      )}
      <ExportOptionsModal
        open={exportOpen}
        rows={exportRows}
        columns={[
          { key: "code", label: "Code" },
          { key: "name", label: "Name" },
          { key: "email", label: "Email" },
          { key: "department", label: "Department" },
          { key: "designation", label: "Designation" },
          { key: "status", label: "Status" },
        ]}
        fileName="employees"
        title="Employee directory"
        onClose={() => setExportOpen(false)}
      />
    </div>
  );
}