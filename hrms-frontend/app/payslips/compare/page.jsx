"use client";

import MainLayout from "../../components/MainLayout.js";
import PayslipComparison from "../../components/features/PayslipComparison.jsx";
import { useSession } from "../../../services/features/utils/useSession.js";

export default function Page() {
  const { employeeId, ready } = useSession();
  return (
    <MainLayout>
      {ready && (
        <div className="mx-auto max-w-5xl rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
          <div className="mb-5">
            <h1 className="text-2xl font-bold text-slate-100">Compare payslips</h1>
            <p className="mt-1 text-sm text-slate-400">Current month next to the previous month. Changes are highlighted.</p>
          </div>
          <PayslipComparison employeeId={employeeId} />
        </div>
      )}
    </MainLayout>
  );
}
