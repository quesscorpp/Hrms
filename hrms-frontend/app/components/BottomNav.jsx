"use client";

// T-06: bottom navigation for phones (< 768px). Highlights the current page.
// FIX: a "More" sheet now links to My Documents, My Assets, My Expenses, My Offboarding, Leave, Holidays and Team Calendar.
import { useEffect, useState } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import {
  LayoutDashboard, CalendarCheck, FileText, ClipboardList, MoreHorizontal, X,
  UserCircle, FolderOpen, PackageCheck, Receipt, DoorOpen, UserCheck, PartyPopper, CalendarDays,
} from "lucide-react";
import useDialogA11y from "./common/useDialogA11y";
import { readSession } from "@/services/features/utils/useSession";

const MAIN = [
  { href: "/my-dashboard", label: "Home", Icon: LayoutDashboard },
  { href: "/my-attendance", label: "Attendance", Icon: CalendarCheck },
  { href: "/my-requests", label: "Requests", Icon: ClipboardList },
  { href: "/payslips", label: "Payslips", Icon: FileText },
];

const MORE = [
  { href: "/profile", label: "My Profile", Icon: UserCircle },
  { href: "/my-documents", label: "My Documents", Icon: FolderOpen },
  { href: "/my-assets", label: "My Assets", Icon: PackageCheck },
  { href: "/my-expenses", label: "My Expenses", Icon: Receipt },
  { href: "/my-offboarding", label: "My Offboarding", Icon: DoorOpen },
  { href: "/leave", label: "Leave", Icon: UserCheck },
  { href: "/holidays", label: "Holidays", Icon: PartyPopper },
  { href: "/team-calendar", label: "Team Calendar", Icon: CalendarDays, roles: ["MANAGER", "HR_ADMIN", "SUPER_ADMIN"] },
];

const isActive = (pathname, href) => pathname === href || pathname.startsWith(`${href}/`);

function MoreSheet({ items, pathname, onClose }) {
  const ref = useDialogA11y(onClose); // Escape closes, Tab stays inside, focus returns to the More button
  return (
    <div className="fixed inset-0 z-50 bg-black/60 md:hidden" onClick={onClose}>
      <div
        role="dialog" aria-modal="true" aria-label="More pages" ref={ref} tabIndex={-1}
        onClick={(e) => e.stopPropagation()}
        className="absolute inset-x-0 bottom-0 rounded-t-2xl border-t border-white/10 bg-[#111833] p-4 pb-[calc(1rem+env(safe-area-inset-bottom))]"
      >
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-semibold text-slate-100">More</h2>
          <button type="button" onClick={onClose} aria-label="Close menu" className="rounded-full p-2 text-slate-300 hover:bg-white/10"><X size={18} aria-hidden="true" /></button>
        </div>
        <ul className="grid grid-cols-3 gap-2">
          {items.map(({ href, label, Icon }) => {
            const active = isActive(pathname, href);
            return (
              <li key={href}>
                <Link href={href} onClick={onClose} aria-current={active ? "page" : undefined}
                  className={`flex h-full flex-col items-center gap-1 rounded-xl border border-white/10 px-2 py-3 text-center text-xs ${active ? "bg-sky-500/15 text-sky-400" : "bg-white/5 text-slate-200"}`}>
                  <Icon size={20} aria-hidden="true" />{label}
                </Link>
              </li>
            );
          })}
        </ul>
      </div>
    </div>
  );
}

export default function BottomNav() {
  const pathname = usePathname() || "";
  const [open, setOpen] = useState(false);
  const [role, setRole] = useState("");

  useEffect(() => { queueMicrotask(() => setRole(readSession().role)); }, []);
  useEffect(() => { queueMicrotask(() => setOpen(false)); }, [pathname]); // close the sheet after navigating

  const moreItems = MORE.filter((i) => !i.roles || i.roles.includes(role));
  const moreActive = moreItems.some((i) => isActive(pathname, i.href));
  const cell = (active) => `flex w-full flex-col items-center gap-0.5 py-2 text-[11px] ${active ? "text-sky-400" : "text-slate-400"}`;

  return (
    <>
      <nav aria-label="Main" className="fixed inset-x-0 bottom-0 z-40 border-t border-white/10 bg-[#0b1020]/95 pb-[env(safe-area-inset-bottom)] backdrop-blur md:hidden">
        <ul className="grid grid-cols-5">
          {MAIN.map(({ href, label, Icon }) => {
            const active = isActive(pathname, href);
            return (
              <li key={href}>
                <Link href={href} aria-current={active ? "page" : undefined} className={cell(active)}>
                  <Icon size={20} aria-hidden="true" />{label}
                </Link>
              </li>
            );
          })}
          <li>
            <button type="button" onClick={() => setOpen(true)} aria-haspopup="dialog" aria-expanded={open} className={cell(moreActive)}>
              <MoreHorizontal size={20} aria-hidden="true" />More
            </button>
          </li>
        </ul>
      </nav>
      {open && <MoreSheet items={moreItems} pathname={pathname} onClose={() => setOpen(false)} />}
    </>
  );
}
