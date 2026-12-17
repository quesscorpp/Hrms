"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Alert from "./Alert.jsx";
import { getLeaveHistory } from "../../../services/features/leaveService.js";
import {
  LEAVE_STATUS_OPTIONS,
  countDays,
  formatDate,
  statusStyles,
} from "../../../services/features/utils/leaveHelpers.js";
import { callApi } from "../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../services/features/utils/getErrorMessage.js";
import { useSession } from "../../../services/features/utils/useSession.js";

/**
 * Props
 *  - employeeId     optional; defaults to the logged-in employee's ID
 *  - refreshKey     change this number to reload the table
 *                   (the form increases it after a successful submit)
 */
export default function LeaveHistoryTable({ employeeId, refreshKey = 0 }) {
  const session = useSession();
  const id = employeeId || session.employeeId || "";

  const [leaves, setLeaves] = useState([]);
  const [statusFilter, setStatusFilter] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const loadHistory = useCallback(async () => {
    if (!id) {
      setLeaves([]);
      setLoading(false);
      setError("");
      return;
    }

    setLoading(true);
    setError("");

    try {
      const result = await callApi(() => getLeaveHistory());

      if (result.ok) {
        const data = result.data;
        const all = Array.isArray(data)
          ? data
          : data?.content ?? data?.leaves ?? [];

        // /leaves returns every request: keep only this employee's.
        const mine = all.filter((leave) => {
          const owner = leave.employeeId ?? leave.employee?.id;
          return (
            owner === undefined ||
            owner === null ||
            String(owner) === String(id)
          );
        });

        setLeaves(mine);
      } else if (result.status === 401 || result.status === 403) {
        setLeaves([]);
        setError("Access denied. Please login again.");
      } else {
        setLeaves([]);
        setError(getErrorMessage(result));
      }
    } catch (err) {
      setLeaves([]);
      setError(err.message || "Could not load leave history.");
    } finally {
      setLoading(false);
    }
  }, [id]);

  // Load on first show and whenever the employee or refresh key changes.
  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      if (id) {
        loadHistory();
      }
    });
  }, [id, loadHistory, refreshKey]);

  const rows = useMemo(() => {
    const list = leaves.map((leave, index) => {
      const start = leave.startDate || leave.fromDate;
      const end = leave.endDate || leave.toDate;

      return {
        key: leave.id ?? leave.leaveId ?? index,
        type: leave.leaveType?.name || leave.leaveType || "—",
        start,
        end,
        days: leave.days ?? leave.totalDays ?? countDays(start, end),
        reason: leave.reason || "",
        status: String(leave.status || "").toUpperCase(),
        attachment: leave.attachmentUrl || leave.attachment || "",
        appliedOn: leave.appliedOn || leave.createdAt || "",
      };
    });

    // Newest first.
    list.sort((a, b) => new Date(b.start) - new Date(a.start));

    return statusFilter
      ? list.filter((row) => row.status === statusFilter)
      : list;
  }, [leaves, statusFilter]);

  return (
    <div className="rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
      <div className="mb-4 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-lg font-bold text-slate-100">Leave History</h2>
          <p className="text-sm text-slate-400">
            Your past and pending leave requests.
          </p>
        </div>

        <div className="flex gap-2">
          <select aria-label="Status filter"
            value={statusFilter}
            onChange={(event) => setStatusFilter(event.target.value)}
            className="rounded-lg border border-white/15 px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-sky-500"
          >
            {LEAVE_STATUS_OPTIONS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>

          <button
            type="button"
            onClick={loadHistory}
            disabled={loading || !id}
            className="rounded-lg bg-slate-800 px-4 py-2 text-sm font-medium text-slate-300 hover:bg-white/10 disabled:opacity-60"
          >
            Refresh
          </button>
        </div>
      </div>

      {!id && (
        <Alert
          type="error"
          message="Employee ID not found. Please login again."
        />
      )}

      <Alert type="error" message={error} />

      {error && (
        <button
          type="button"
          onClick={loadHistory}
          disabled={loading || !id}
          className="mb-4 rounded-lg bg-slate-800 px-4 py-2 text-sm hover:bg-white/10 disabled:opacity-60"
        >
          Try again
        </button>
      )}

      <div className="overflow-x-auto rounded-lg border border-white/10">
        <table className="min-w-full text-left text-sm">
          <thead className="bg-[#0f1a2e] text-xs uppercase text-slate-400">
            <tr>
              <th className="px-4 py-3">Leave Type</th>
              <th className="px-4 py-3">From</th>
              <th className="px-4 py-3">To</th>
              <th className="px-4 py-3">Days</th>
              <th className="px-4 py-3">Reason</th>
              <th className="px-4 py-3">Status</th>
              <th className="px-4 py-3">Attachment</th>
              <th className="px-4 py-3">Applied On</th>
            </tr>
          </thead>

          <tbody className="divide-y divide-gray-100">
            {loading && (
              <tr>
                <td
                  colSpan={8}
                  className="px-4 py-10 text-center text-slate-400"
                >
                  Loading leave history...
                </td>
              </tr>
            )}

            {!loading && rows.length === 0 && (
              <tr>
                <td colSpan={8} className="px-4 py-14 text-center">
                  <p className="text-4xl">🌴</p>
                  <p className="mt-2 font-semibold text-slate-300">
                    No Leave Requests Found
                  </p>
                  <p className="text-sm text-slate-400">
                    {statusFilter
                      ? "No requests with this status."
                      : error
                        ? "We could not load your leave history."
                        : "Leave requests you apply for will appear here."}
                  </p>
                </td>
              </tr>
            )}

            {!loading &&
              rows.map((row) => (
                <tr key={row.key} className="hover:bg-white/5">
                  <td className="whitespace-nowrap px-4 py-3 font-medium text-slate-100">
                    {row.type}
                  </td>
                  <td className="whitespace-nowrap px-4 py-3 text-slate-300">
                    {formatDate(row.start)}
                  </td>
                  <td className="whitespace-nowrap px-4 py-3 text-slate-300">
                    {formatDate(row.end)}
                  </td>
                  <td className="px-4 py-3 text-slate-300">{row.days}</td>
                  <td className="max-w-xs px-4 py-3 text-slate-300">
                    <span className="block truncate" title={row.reason}>
                      {row.reason || "—"}
                    </span>
                  </td>
                  <td className="px-4 py-3">
                    <span
                      className={`inline-block rounded-full px-3 py-1 text-xs font-semibold ${
                        statusStyles[row.status] || "bg-slate-800 text-slate-300"
                      }`}
                    >
                      {row.status
                        ? row.status.charAt(0) +
                          row.status.slice(1).toLowerCase()
                        : "—"}
                    </span>
                  </td>
                  <td className="px-4 py-3">
                    {row.attachment ? (
                      <a
                        href={row.attachment}
                        target="_blank"
                        rel="noreferrer"
                        className="text-sky-400 hover:underline"
                      >
                        View
                      </a>
                    ) : (
                      "—"
                    )}
                  </td>
                  <td className="whitespace-nowrap px-4 py-3 text-slate-300">
                    {formatDate(row.appliedOn)}
                  </td>
                </tr>
              ))}
          </tbody>
        </table>
      </div>

      {!loading && rows.length > 0 && (
        <p className="mt-3 text-xs text-slate-400">
          Showing {rows.length} of {leaves.length} requests
        </p>
      )}
    </div>
  );
}
