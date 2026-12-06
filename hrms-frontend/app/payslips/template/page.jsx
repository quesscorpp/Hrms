"use client";

import MainLayout from "../../components/MainLayout.js";
import PayslipTemplateEditor from "../../components/features/PayslipTemplateEditor.jsx";
import { useSession } from "../../../services/features/utils/useSession.js";

const ALLOWED = ["SUPER_ADMIN", "HR_ADMIN", "FINANCE_ADMIN"];

export default function Page() {
  const { role, ready } = useSession();
  return (
    <MainLayout>
      {ready && !ALLOWED.includes(role) && (
        <div className="mx-auto max-w-xl rounded-2xl bg-[#111833] p-10 text-center shadow-sm">
          <p className="text-4xl">🔒</p>
          <p className="mt-2 font-semibold text-slate-300">You do not have access</p>
          <p className="text-sm text-slate-400">Only HR and Finance admins can edit the payslip template.</p>
        </div>
      )}
      {ready && ALLOWED.includes(role) && (
        <div className="mx-auto max-w-5xl rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
          <div className="mb-5">
            <h1 className="text-2xl font-bold text-slate-100">Payslip template</h1>
            <p className="mt-1 text-sm text-slate-400">Drag the fields to design how the payslip PDF looks.</p>
          </div>
          <PayslipTemplateEditor />
        </div>
      )}
    </MainLayout>
  );
}
