"use client";

import MainLayout from "../components/MainLayout.js";
import MyDocuments from "../components/features/MyDocuments.jsx";
import { useSession } from "../../services/features/utils/useSession.js";

export default function Page() {
  const { employeeId, ready } = useSession();
  return (
    <MainLayout>
      <div className="mb-6">
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">My Documents</h1>
        <p className="mt-3 text-sm text-slate-400">Upload your documents and see whether HR has verified them.</p>
      </div>
      {ready && <MyDocuments employeeId={employeeId} />}
    </MainLayout>
  );
}
