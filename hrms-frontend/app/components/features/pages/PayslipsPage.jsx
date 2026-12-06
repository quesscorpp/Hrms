"use client";

import EmployeePayslipHistory from "../EmployeePayslipHistory.jsx";
import Link from "next/link";
import { useSession } from "../../../../services/features/utils/useSession.js";

// T-18  "My Payslips" (employee self-service)
export default function PayslipsPage() {
  const { employeeId, role, ready } = useSession();
  const canEditTemplate = ["SUPER_ADMIN", "HR_ADMIN", "FINANCE_ADMIN"].includes(role);
  if (!ready) return null; // wait until the logged-in user has been read

  return (
    <div className="mx-auto max-w-5xl rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
      <div className="mb-5">
        <h1 className="text-2xl font-bold text-slate-100">My Payslips</h1>
        <p className="mt-1 text-sm text-slate-400">
          Your past payslips. Open one to preview it, or download the PDF.
        </p>
      </div>
      <div className="mb-5 flex flex-wrap gap-2 text-sm">
        <Link href="/payslips/compare" className="rounded-full bg-white/5 px-4 py-2 text-slate-200 hover:bg-white/10">Compare months</Link>
        <Link href="/payslips/tax-card" className="rounded-full bg-white/5 px-4 py-2 text-slate-200 hover:bg-white/10">Tax card (YTD)</Link>
        {canEditTemplate && (
          <Link href="/payslips/template" className="rounded-full bg-white/5 px-4 py-2 text-slate-200 hover:bg-white/10">Payslip template</Link>
        )}
      </div>
      <EmployeePayslipHistory employeeId={employeeId} />
    </div>
  );
}
