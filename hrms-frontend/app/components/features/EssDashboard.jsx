"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import AttendanceWidget from "./AttendanceWidget.jsx";
import StatusBadge from "./StatusBadge.jsx";
import { getTodayAttendance } from "../../../services/features/attendanceService.js";
import { getPayslips, normalizePayslips } from "../../../services/features/payslipService.js";
import { getLeaveBalances } from "../../../services/leaveService.js";
import { callApi } from "../../../services/features/utils/callApi.js";
import { useSession } from "../../../services/features/utils/useSession.js";

const money = (n) => `₹${Number(n || 0).toLocaleString("en-IN")}`;

function Card({ title, children, href, linkLabel }) {
  return (
    <div className="flex flex-col rounded-2xl bg-[#111833] p-5 shadow-sm">
      <h2 className="mb-3 font-semibold text-slate-100">{title}</h2>
      <div className="flex-1">{children}</div>
      {href && (
        <Link href={href} className="mt-4 text-sm font-medium text-sky-300 hover:text-sky-200">
          {linkLabel}
        </Link>
      )}
    </div>
  );
}

export default function EssDashboard() {
  const { employeeId, fullName, ready } = useSession();
  const [today, setToday] = useState(undefined); // undefined = loading, null = failed
  const [balances, setBalances] = useState(undefined);
  const [payslips, setPayslips] = useState(undefined);

  useEffect(() => {
    if (!ready || !employeeId) return;
    callApi(() => getTodayAttendance(employeeId)).then((r) => setToday(r.ok ? r.data : null));
    getLeaveBalances().then(setBalances).catch(() => setBalances(null));
    callApi(() => getPayslips(employeeId)).then((r) =>
      setPayslips(r.ok ? normalizePayslips(r.data).slice(0, 3) : null)
    );
  }, [ready, employeeId]);

  const state = today?.checkedIn && today?.checkedOut ? "COMPLETED" : today?.checkedIn ? "PRESENT" : "PENDING";
  const stateLabel = { COMPLETED: "Day completed", PRESENT: "Checked in", PENDING: "Not checked in" }[state];

  return (
    <div className="space-y-6">
      <div>
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">
          Welcome{fullName ? `, ${fullName}` : ""}
        </h1>
        <p className="mt-3 text-sm text-slate-400">Your attendance, leave and payslips at a glance.</p>
      </div>

      {ready && !employeeId && (
        <p className="rounded-xl bg-yellow-500/10 p-4 text-sm text-yellow-300">
          Your account is not linked to an employee ID yet, so these cards cannot load. Ask HR to link it.
        </p>
      )}

      <div className="grid gap-4 md:grid-cols-3">
        <Card title="Check-In Status">
          {today === undefined ? <p className="text-sm text-slate-400">Loading...</p>
            : today === null ? <p className="text-sm text-red-300">Could not load today&apos;s status.</p>
            : (
              <>
                <StatusBadge status={state} label={stateLabel} />
                <p className="mt-3 text-sm text-slate-400">In: <span className="text-slate-200">{today.checkInTime || "—"}</span></p>
                <p className="text-sm text-slate-400">Out: <span className="text-slate-200">{today.checkOutTime || "—"}</span></p>
              </>
            )}
        </Card>

        <Card title="Leave Balance" href="/leave" linkLabel="Apply for leave">
          {balances === undefined ? <p className="text-sm text-slate-400">Loading...</p>
            : balances === null ? <p className="text-sm text-red-300">Could not load leave balance.</p>
            : balances.length === 0 ? <p className="text-sm text-slate-400">No leave types set up yet.</p>
            : balances.map((b) => (
              <div key={b.id} className="flex justify-between py-1 text-sm">
                <span className="text-slate-300">{b.name}</span>
                <span className="font-semibold text-slate-100">
                  {b.remaining === null || b.remaining === undefined ? "—" : b.remaining}
                  {b.total ? <span className="font-normal text-slate-500"> / {b.total}</span> : null}
                </span>
              </div>
            ))}
        </Card>

        <Card title="Recent Payslips" href="/payslips" linkLabel="View all payslips">
          {payslips === undefined ? <p className="text-sm text-slate-400">Loading...</p>
            : payslips === null ? <p className="text-sm text-red-300">Could not load payslips.</p>
            : payslips.length === 0 ? <p className="text-sm text-slate-400">No payslips yet.</p>
            : payslips.map((p) => (
              <div key={p.id} className="flex justify-between py-1 text-sm">
                <span className="text-slate-300">{p.month}</span>
                <span className="font-semibold text-slate-100">{money(p.net)}</span>
              </div>
            ))}
        </Card>
      </div>

      {/* T-38 check-in / check-out widget */}
      <AttendanceWidget />
    </div>
  );
}
