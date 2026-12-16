"use client";

import MainLayout from "../components/MainLayout.js";
import MyExpenses from "../components/features/MyExpenses.jsx";
import { useSession } from "../../services/features/utils/useSession.js";

export default function Page() {
  const { employeeId, ready } = useSession();
  return (
    <MainLayout>
      {ready && (
        <div className="mx-auto max-w-5xl rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
          <div className="mb-5">
            <h1 className="text-2xl font-bold text-slate-100">My expenses</h1>
            <p className="mt-1 text-sm text-slate-400">Submit expense claims with a receipt photo and track their approval.</p>
          </div>
          <MyExpenses employeeId={employeeId} />
        </div>
      )}
    </MainLayout>
  );
}
