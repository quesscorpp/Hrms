"use client";

// T-37  Employee dashboard: Check-In status, Leave balance, Recent payslips + the check-in/out widget.
import { useEffect, useState } from "react";
import Link from "next/link";
import { LogIn, CalendarDays, FileText } from "lucide-react";
import MainLayout from "../components/MainLayout";
import AttendanceWidget from "../components/AttendanceWidget";
import StatusBadge from "../components/common/StatusBadge";
import { readSession } from "@/services/features/utils/useSession";
import { getTodayAttendance } from "@/services/attendanceService";
import { getLeaveBalances } from "@/services/leaveService";
import { getPayslips, normalizePayslips } from "@/services/features/payslipService";

const money = (n) => `₹${Number(n || 0).toLocaleString("en-IN")}`;

function Card({ icon: Icon, title, href, linkText, children, tone }) {
  return (
    <div className="rounded-2xl border border-white/10 bg-white/5 p-5">
      <div className="mb-3 flex items-center justify-between">
        <div className="flex items-center gap-2">
          <span className={`flex h-9 w-9 items-center justify-center rounded-xl ${tone}`}><Icon size={18} /></span>
          <h2 className="font-semibold text-slate-100">{title}</h2>
        </div>
        <Link href={href} className="text-xs text-sky-400 hover:underline">{linkText}</Link>
      </div>
      {children}
    </div>
  );
}

export default function MyDashboardPage() {
  const [name, setName] = useState("");
  const [today, setToday] = useState({ state: "loading" });
  const [balances, setBalances] = useState({ state: "loading", list: [] });
  const [payslips, setPayslips] = useState({ state: "loading", list: [] });

  useEffect(() => {
    queueMicrotask(async () => {
      const { employeeId, fullName } = readSession();
      setName(fullName);

      const [t, b, p] = await Promise.allSettled([
        employeeId ? getTodayAttendance(employeeId) : Promise.reject(new Error("no id")),
        getLeaveBalances(),
        employeeId ? getPayslips(employeeId) : Promise.reject(new Error("no id")),
      ]);
      setToday(t.status === "fulfilled" ? { state: "ok", data: t.value || {} } : { state: "error" });
      setBalances(b.status === "fulfilled" ? { state: "ok", list: b.value } : { state: "error", list: [] });
      setPayslips(p.status === "fulfilled" ? { state: "ok", list: normalizePayslips(p.value.data).slice(0, 3) } : { state: "error", list: [] });
    });
  }, []);

  const inTime = today.data?.checkInTime || today.data?.checkIn;
  const outTime = today.data?.checkOutTime || today.data?.checkOut;

  return (
    <MainLayout>
      <div className="mb-6">
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">
          {name ? `Hello, ${name.split(" ")[0]}` : "My Dashboard"}
        </h1>
        <p className="mt-3 text-sm text-slate-400">Your attendance, leave and payslips in one place.</p>
      </div>

      <div className="mb-6 grid gap-4 md:grid-cols-2 xl:grid-cols-3">
        <Card icon={LogIn} title="Check-In" href="/my-attendance" linkText="History" tone="bg-sky-500/15 text-sky-400">
          {today.state === "loading" && <p className="text-sm text-slate-400">Loading...</p>}
          {today.state === "error" && <p className="text-sm text-slate-400">Could not load today&apos;s attendance.</p>}
          {today.state === "ok" && (
            <div className="space-y-2 text-sm text-slate-300">
              <p>In: <span className="font-semibold text-slate-100">{inTime || "Not checked in"}</span></p>
              <p>Out: <span className="font-semibold text-slate-100">{outTime || "-"}</span></p>
              <StatusBadge status={today.data.status || (outTime ? "COMPLETED" : inTime ? "PRESENT" : "PENDING")} />
            </div>
          )}
        </Card>

        <Card icon={CalendarDays} title="Leave Balance" href="/leave" linkText="Apply" tone="bg-green-500/15 text-green-400">
          {balances.state === "loading" && <p className="text-sm text-slate-400">Loading...</p>}
          {balances.state === "error" && <p className="text-sm text-slate-400">Could not load leave balance.</p>}
          {balances.state === "ok" && balances.list.length === 0 && <p className="text-sm text-slate-400">No leave types found.</p>}
          <ul className="space-y-2 text-sm">
            {balances.list.slice(0, 4).map((b) => (
              <li key={b.id} className="flex justify-between text-slate-300">
                <span>{b.name}</span>
                <span className="font-semibold text-slate-100">
                  {b.remaining === null ? "-" : b.remaining}{b.total !== null && <span className="font-normal text-slate-500"> / {b.total}</span>}
                </span>
              </li>
            ))}
          </ul>
        </Card>

        <Card icon={FileText} title="Recent Payslips" href="/payslips" linkText="View all" tone="bg-purple-500/15 text-purple-400">
          {payslips.state === "loading" && <p className="text-sm text-slate-400">Loading...</p>}
          {payslips.state === "error" && <p className="text-sm text-slate-400">Could not load payslips.</p>}
          {payslips.state === "ok" && payslips.list.length === 0 && <p className="text-sm text-slate-400">No payslips yet.</p>}
          <ul className="space-y-2 text-sm">
            {payslips.list.map((p) => (
              <li key={p.id} className="flex justify-between text-slate-300">
                <span>{p.month}</span>
                <span className="font-semibold text-slate-100">{money(p.net)}</span>
              </li>
            ))}
          </ul>
        </Card>
      </div>

      <nav aria-label="Quick links" className="mb-6 flex flex-wrap gap-2 text-sm">
        {[["/payslips", "Payslips & tax card"], ["/my-assets", "My assets"], ["/my-expenses", "Claim an expense"], ["/my-offboarding", "My offboarding"]].map(([href, text]) => (
          <Link key={href} href={href} className="rounded-full bg-white/5 px-4 py-2 text-slate-200 hover:bg-white/10">{text}</Link>
        ))}
      </nav>

      <AttendanceWidget />
    </MainLayout>
  );
}
