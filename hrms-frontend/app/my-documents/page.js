"use client";

import MainLayout from "../components/MainLayout";
import MyDocuments from "../components/features/MyDocuments.jsx";

// T-01: employee "My Documents"
export default function Page() {
  return (
    <MainLayout>
      <div className="mx-auto max-w-5xl rounded-2xl bg-[#111833] p-4 shadow-sm sm:p-6">
        <div className="mb-5">
          <h1 className="text-2xl font-bold text-slate-100">My documents</h1>
          <p className="mt-1 text-sm text-slate-400">Your uploaded documents and their review status. Rejected documents show the reason.</p>
        </div>
        <MyDocuments />
      </div>
    </MainLayout>
  );
}
