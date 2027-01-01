"use client";

import { useState, useEffect } from "react";
import { useRouter } from "next/navigation";
import MainLayout from "../components/MainLayout";
import ManagerApprovals from "../components/ManagerApprovals"; // Srilekha: S-11 approvals
import TeamCalendar from "../components/TeamCalendar"; // Tintu: T-11 calendar
import TeamsProjects from "../components/TeamsProjects"; // Srilekha: HRMS-29 teams and projects
import { IS_DEMO } from "@/services/managerService";

// Only managers use the Manager Portal. In demo mode a Super Admin may also open it,
// so the screen can be tested without a manager account.
// Manager approves the team; HR Admin / Super Admin approve anyone (backend allows it).
const ALLOWED_ROLES = ["MANAGER", "HR_ADMIN", "SUPER_ADMIN"];

export default function ManagerPortalPage() {
  const router = useRouter();
  const [allowed, setAllowed] = useState(false);
  const [tab, setTab] = useState("approvals"); // "approvals" | "teams"

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      try {
        const user = JSON.parse(localStorage.getItem("user") || "{}");
        if (ALLOWED_ROLES.includes(user.role)) {
          setAllowed(true);
        } else {
          router.replace("/dashboard");
        }
      } catch {
        router.replace("/login");
      }
    });
  }, [router]);

  if (!allowed) return null;

  return (
    <MainLayout>
      <div className="mb-8">
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">
          Manager Portal
        </h1>
        <p className="mt-3 text-sm text-slate-400">
          Approve your team&apos;s leave and see who is away.
        </p>
      </div>

      {IS_DEMO && (
        <p className="mb-6 rounded-xl border border-orange-500/30 bg-orange-500/10 px-4 py-2.5 text-xs text-orange-300">
          Demo mode: sample data, nothing is saved.
        </p>
      )}

      <div role="tablist" aria-label="Manager Portal sections" className="mb-6 flex gap-2">
        {[
          ["approvals", "Approvals & calendar"],
          ["teams", "Teams & Projects"],
        ].map(([id, text]) => (
          <button
            key={id}
            type="button"
            role="tab"
            aria-selected={tab === id}
            onClick={() => setTab(id)}
            className={`rounded-full px-4 py-2 text-sm font-medium ${tab === id ? "bg-sky-500 text-white" : "bg-white/5 text-slate-300 hover:bg-white/10"}`}
          >
            {text}
          </button>
        ))}
      </div>

      {tab === "approvals" ? (
        <>
          {/* Srilekha: Pending Approvals */}
          <ManagerApprovals />

          {/* Tintu: Team Attendance & Leave calendar */}
          <TeamCalendar />
        </>
      ) : (
        <TeamsProjects />
      )}
    </MainLayout>
  );
}
