"use client";

import { LogOut } from "lucide-react";
import { logoutUser } from "../../services/authService";
import { useSession } from "../../services/features/utils/useSession.js";
import ThemeToggle from "./ThemeToggle";
import NotificationBell from "./NotificationBell";
import RoleBadge from "./RoleBadge";
import SessionExpiryWatcher from "./SessionExpiryWatcher";

export default function Header() {
  const { fullName, role } = useSession();

  const handleLogout = async () => {
    try {
      await logoutUser();
    } catch (error) {
      console.error("Logout error:", error);
    }

    ["token", "user", "employeeId", "role", "fullName"].forEach((key) =>
      localStorage.removeItem(key)
    );
    sessionStorage.clear();
    window.location.replace(new URL("/login", window.location.origin).href);
  };

  // First letter of the name for the avatar.
  // T-43: the title follows the role (it used to say "HR Dashboard" for everybody)
  const title =
    { EMPLOYEE: "My Workspace", MANAGER: "Manager Workspace", FINANCE_ADMIN: "Finance Dashboard" }[role] ||
    "HR Dashboard";

  const initial = fullName?.charAt(0)?.toUpperCase() || "U";

  return (
    <>
    <header role="banner" className="sticky top-0 z-30 flex h-16 items-center justify-between border-b border-white/10 bg-[#0b1020]/90 px-4 backdrop-blur md:px-8">
      <div className="ml-12 md:ml-0">
        <p className="text-xs text-slate-400">Welcome back</p>
        <p className="text-base font-medium text-slate-100">{title}</p>
      </div>

      <div className="flex items-center gap-4">
        <div className="flex items-center gap-3">
          <div className="rounded-full border-2 border-[#2a8fd0] p-0.5">
            <div className="flex h-8 w-8 items-center justify-center rounded-full bg-slate-800 text-sm font-semibold text-sky-300">
              {initial}
            </div>
          </div>

          <div className="hidden sm:block">
            <p className="text-sm font-medium text-slate-100">
              {fullName || "User"}
            </p>
            <RoleBadge role={role} />
          </div>
        </div>

        <NotificationBell />
        <ThemeToggle />

        <button
          type="button"
          onClick={handleLogout}
          aria-label="Logout"
          className="flex items-center gap-2 rounded-full bg-slate-700/40 px-4 py-2 text-sm font-medium transition hover:bg-red-500/20 hover:text-red-300"
        >
          <LogOut size={16} />
          <span className="hidden sm:inline">Logout</span>
        </button>
      </div>
    </header>
    <SessionExpiryWatcher />
    </>
  );
}