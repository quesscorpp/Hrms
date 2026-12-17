"use client";

import { useState, useEffect } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import {
  Menu,
  X,
  LayoutDashboard,
  Users,
  CalendarCheck,
  UserCheck,
  FileText,
  CalendarClock,
  UserCircle,
  Database,
  ScrollText,
  PartyPopper,
  LogOut,
  Building2,
  UserPlus,
  Briefcase,
  FileCheck2,
  Clock,
  ClipboardCheck,
  Wallet,
  Banknote,
  ClipboardList,
  CalendarDays,
  Receipt,
  CheckSquare,
  UserMinus,
  BarChart3,
  ToggleRight,
  Laptop,
  MapPin,
  Timer,
  PackageCheck,
  DoorOpen,
  FolderOpen,
} from "lucide-react";
import { logoutUser } from "../../services/authService";
import { getPendingCount } from "../../services/documentService";
import { useMyFeatureFlags, isModuleOff } from "../../services/featureFlags";

export default function Sidebar() {
  // S-43: closed on a phone, open on a computer (decided after the first render)
  const [isOpen, setIsOpen] = useState(false);
  const [role, setRole] = useState("");
  const [pendingDocs, setPendingDocs] = useState(0);
  const pathname = usePathname();

  // T-06: the bottom navigation bar's "More" button opens this drawer
  useEffect(() => {
    const open = () => setIsOpen(true);
    window.addEventListener("hrms:open-sidebar", open);
    return () => window.removeEventListener("hrms:open-sidebar", open);
  }, []);
  const featureFlags = useMyFeatureFlags(); // S-9.1: modules the Super Admin switched off disappear live

  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      try {
        const user = JSON.parse(localStorage.getItem("user") || "{}");
        const r = user.role && typeof user.role === "object" ? user.role.name : user.role;
        setRole(String(r || ""));
      } catch {
        setRole("");
      }
      setIsOpen(window.innerWidth >= 768);
    });
  }, []);

  // red number on "Documents" = how many documents wait for review.
  // The Documents page fires "documents-changed" after every action.
  useEffect(() => {
    if (!["SUPER_ADMIN", "HR_ADMIN"].includes(role)) return;
    const load = () =>
      getPendingCount()
        .then(setPendingDocs)
        .catch(() => {});
    load();
    window.addEventListener("documents-changed", load);
    return () => window.removeEventListener("documents-changed", load);
  }, [role]);

  // S-43 Role based menu. "roles" = who sees the item.
  const ALL = ["SUPER_ADMIN", "HR_ADMIN", "FINANCE_ADMIN", "MANAGER", "EMPLOYEE"];
  const HR = ["SUPER_ADMIN", "HR_ADMIN"];
  const PAY = ["SUPER_ADMIN", "HR_ADMIN", "FINANCE_ADMIN"];

  const menuItems = [
    { name: "Dashboard", href: "/dashboard", icon: LayoutDashboard, roles: PAY },
    { name: "My Dashboard", href: "/my-dashboard", icon: LayoutDashboard, roles: ["MANAGER", "EMPLOYEE"] },
    { name: "Employees", href: "/employees", icon: Users, roles: HR },
    { name: "Onboarding", href: "/onboarding", icon: ClipboardList, roles: HR },
    { name: "Master Data", href: "/master-data", icon: Database, roles: HR },
    { name: "Recruitment", href: "/recruitment", icon: Briefcase, roles: HR },
    { name: "Documents", href: "/documents", icon: FileCheck2, roles: HR },
    { name: "Attendance", href: "/attendance", icon: CalendarCheck, roles: HR },
    { name: "Shifts", href: "/shifts", icon: Clock, roles: HR },
    { name: "Leave Policies", href: "/leave/policies", icon: ScrollText, roles: HR },
    { name: "Team Calendar", href: "/team-calendar", icon: CalendarDays, roles: [...HR, "MANAGER"] },
    // Managers approve their team's leave; HR Admin / Super Admin approve anyone's (backend allows it)
    { name: "Manager Portal", href: "/manager", icon: ClipboardCheck, roles: ["MANAGER", "HR_ADMIN", "SUPER_ADMIN"] },
    { name: "Approvals", href: "/manager/approvals", icon: CheckSquare, roles: ["MANAGER", "HR_ADMIN", "FINANCE_ADMIN", "SUPER_ADMIN"] },
    { name: "Offboarding", href: "/offboarding", icon: UserMinus, roles: HR },
    { name: "Geofence & Wi-Fi", href: "/attendance/geofence", icon: MapPin, roles: HR },
    { name: "OT & Regularization", href: "/manager/ot-regularization", icon: Timer, roles: ["MANAGER", "HR_ADMIN", "SUPER_ADMIN"] },
    { name: "Assets", href: "/assets", icon: Laptop, roles: HR },
    { name: "Expense Claims", href: "/expenses/admin", icon: Receipt, roles: PAY },
    { name: "Reports", href: "/reports", icon: BarChart3, roles: PAY },
    { name: "Salary Structure", href: "/salary-structure", icon: Wallet, roles: PAY },
    { name: "Payroll", href: "/payroll", icon: Banknote, roles: PAY },
    { name: "Payroll Draft", href: "/payroll/draft", icon: Receipt, roles: PAY },
    { name: "My Attendance", href: "/my-attendance", icon: CalendarClock, roles: ["MANAGER", "EMPLOYEE"] },
    { name: "Leave", href: "/leave", icon: UserCheck, roles: ["SUPER_ADMIN", "HR_ADMIN", "MANAGER", "EMPLOYEE"] },
    { name: "My Payslips", href: "/payslips", icon: FileText, roles: ALL },
    { name: "My Requests", href: "/my-requests", icon: Timer, roles: ["MANAGER", "EMPLOYEE", "HR_ADMIN", "FINANCE_ADMIN"] },
    { name: "My Assets", href: "/my-assets", icon: PackageCheck, roles: ["MANAGER", "EMPLOYEE", "HR_ADMIN", "FINANCE_ADMIN"] },
    { name: "My Expenses", href: "/my-expenses", icon: Receipt, roles: ["MANAGER", "EMPLOYEE", "HR_ADMIN", "FINANCE_ADMIN"] },
    { name: "My Documents", href: "/my-documents", icon: FolderOpen, roles: ["MANAGER", "EMPLOYEE", "HR_ADMIN", "FINANCE_ADMIN"] },
    { name: "My Offboarding", href: "/my-offboarding", icon: DoorOpen, roles: ["MANAGER", "EMPLOYEE", "HR_ADMIN", "FINANCE_ADMIN"] },
    { name: "Holidays", href: "/holidays", icon: PartyPopper, roles: ALL },
    { name: "My Profile", href: "/profile", icon: UserCircle, roles: ["MANAGER", "EMPLOYEE", "HR_ADMIN"] },
    { name: "Organization", href: "/organization", icon: Building2, roles: ["SUPER_ADMIN"] },
    { name: "Add User", href: "/users/new", icon: UserPlus, roles: ["SUPER_ADMIN"] },
    { name: "Feature Flags", href: "/admin/feature-flags", icon: ToggleRight, roles: ["SUPER_ADMIN"] },
  ];

  const visibleItems = menuItems.filter(
    (item) => item.roles.includes(role) && !isModuleOff(featureFlags, item.href)
  );

  // on a phone, close the menu after a link is tapped
  const closeOnMobile = () => {
    if (window.innerWidth < 768) setIsOpen(false);
  };

  // Highlight only ONE menu item: the longest matching path.
  // (Without this, /payroll/draft would light up both "Payroll" and "Payroll Draft".)
  const activeHref = visibleItems
    .filter((i) => pathname === i.href || pathname.startsWith(`${i.href}/`))
    .sort((a, b) => b.href.length - a.href.length)[0]?.href;

  const handleLogout = async () => {
    try {
      await logoutUser();
    } catch (error) {
      console.error("Logout error:", error);
    }

    localStorage.removeItem("token");
    localStorage.removeItem("user");
    window.location.assign(new URL("/login", window.location.origin).href);
  };

  return (
    <>
      {/* S-43 dark backdrop behind the open menu on a phone: tap it to close */}
      {isOpen && (
        <div
          className="fixed inset-0 z-30 bg-black/60 md:hidden"
          onClick={() => setIsOpen(false)}
          aria-hidden="true"
        />
      )}

      {/* Mobile menu button (hamburger) */}
      <button
        onClick={() => setIsOpen(!isOpen)}
        aria-label="Open or close the menu"
        aria-expanded={isOpen}
        className="fixed left-4 top-3 z-50 flex h-10 w-10 items-center justify-center rounded-full bg-sky-500 text-white shadow-lg md:hidden"
      >
        {isOpen ? <X size={20} /> : <Menu size={20} />}
      </button>

      <aside
        aria-label="Sidebar"
        className={`fixed left-0 top-0 z-40 flex h-screen flex-col border-r border-white/10 bg-[#080d1a] text-slate-200 transition-all duration-300
          ${isOpen ? "w-64 translate-x-0" : "w-20 -translate-x-full md:translate-x-0"}
        `}
      >
        {/* Logo + collapse button (desktop) */}
        <div className="flex h-16 shrink-0 items-center border-b border-white/10 px-4">
          <div className="flex items-center gap-3">
            <div className="rounded-full border-2 border-[#2a8fd0] p-0.5">
              <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-slate-800 text-sky-300">
                <Building2 size={16} />
              </div>
            </div>
            {isOpen && <h1 className="text-base font-semibold">HRMS</h1>}
          </div>

          <button
            onClick={() => setIsOpen(!isOpen)}
            aria-label={isOpen ? "Collapse the menu" : "Expand the menu"}
            className="ml-auto hidden rounded-full p-2 text-slate-400 transition hover:bg-white/10 hover:text-white md:block"
          >
            {isOpen ? <X size={18} /> : <Menu size={18} />}
          </button>
        </div>

        {/* Menu */}
        <div className="flex-1 overflow-y-auto px-3 pb-3 pt-6">
          {isOpen && (
            <p className="mb-3 px-3 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              Menu
            </p>
          )}

          <nav aria-label="Main menu" className="space-y-1">
            {visibleItems.map((item) => {
              const Icon = item.icon;

              const isActive = item.href === activeHref;

              const showBadge = item.href === "/documents" && pendingDocs > 0;

              return (
                <Link
                  key={item.name}
                  href={item.href}
                  onClick={closeOnMobile}
                  aria-current={isActive ? "page" : undefined}
                  title={!isOpen ? item.name : undefined}
                  className={`relative flex items-center gap-3 rounded-full px-4 py-2.5 text-sm font-medium transition
                    ${
                      isActive
                        ? "bg-sky-500/15 text-sky-400"
                        : "text-slate-400 hover:bg-white/5 hover:text-white"
                    }
                    ${!isOpen ? "justify-center px-0" : ""}
                  `}
                >
                  <Icon size={18} className="shrink-0" />
                  {isOpen && <span>{item.name}</span>}

                  {/* pending documents badge */}
                  {showBadge && isOpen && (
                    <span className="ml-auto rounded-full bg-red-500 px-2 py-0.5 text-[11px] font-semibold text-white" aria-label={`${pendingDocs} documents pending`}>
                      {pendingDocs > 99 ? "99+" : pendingDocs}
                    </span>
                  )}
                  {showBadge && !isOpen && (
                    <span className="absolute right-3 top-2 h-2.5 w-2.5 rounded-full bg-red-500" />
                  )}
                </Link>
              );
            })}
          </nav>
        </div>

        {/* Logout */}
        <div className="shrink-0 border-t border-white/10 p-3">
          <button
            onClick={handleLogout}
            title={!isOpen ? "Logout" : undefined}
            className={`flex w-full items-center gap-3 rounded-full px-4 py-2.5 text-sm font-medium text-slate-400 transition hover:bg-red-500/10 hover:text-red-400
              ${!isOpen ? "justify-center px-0" : ""}
            `}
          >
            <LogOut size={18} />
            {isOpen && <span>Logout</span>}
          </button>
        </div>
      </aside>
    </>
  );
}
