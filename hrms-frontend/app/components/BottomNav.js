"use client";

// T-06  Bottom navigation bar for phones (screen < 768px). Hidden from 768px up, where the sidebar is used.
//  - the current page is highlighted (aria-current="page" + colour + bar on top)
//  - "More" opens the full sidebar drawer
//  - keeps clear of the iPhone home bar (safe-area inset)
import { useEffect, useState } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { CalendarClock, FileText, LayoutDashboard, Menu, Timer } from "lucide-react";
import { readSession } from "@/services/features/utils/useSession";

const MANAGEMENT = ["SUPER_ADMIN", "HR_ADMIN", "FINANCE_ADMIN"];

export default function BottomNav() {
  const pathname = usePathname() || "";
  const [role, setRole] = useState("");

  useEffect(() => {
    queueMicrotask(() => setRole(readSession().role));
  }, []);

  const home = MANAGEMENT.includes(role) ? "/dashboard" : "/my-dashboard";
  const items = [
    { name: "Home", href: home, icon: LayoutDashboard },
    { name: "Attendance", href: "/my-attendance", icon: CalendarClock },
    { name: "Requests", href: "/my-requests", icon: Timer },
    { name: "Payslips", href: "/payslips", icon: FileText },
  ];

  const isActive = (href) => pathname === href || pathname.startsWith(`${href}/`);

  const base = "relative flex min-h-[56px] flex-1 flex-col items-center justify-center gap-0.5 px-1 text-[11px] font-medium transition";

  return (
    <nav
      aria-label="Bottom navigation"
      className="fixed inset-x-0 bottom-0 z-40 border-t border-white/10 bg-[#0f1a2e]/95 backdrop-blur md:hidden"
      style={{ paddingBottom: "env(safe-area-inset-bottom, 0px)" }}
    >
      <ul className="flex">
        {items.map(({ name, href, icon: Icon }) => {
          const active = isActive(href);
          return (
            <li key={name} className="flex flex-1">
              <Link
                href={href}
                aria-current={active ? "page" : undefined}
                className={`${base} ${active ? "text-sky-400" : "text-slate-400 hover:text-white"}`}
              >
                {active && <span aria-hidden="true" className="absolute inset-x-4 top-0 h-0.5 rounded-b bg-sky-400" />}
                <Icon size={20} aria-hidden="true" />
                <span>{name}</span>
              </Link>
            </li>
          );
        })}
        <li className="flex flex-1">
          <button
            type="button"
            onClick={() => window.dispatchEvent(new Event("hrms:open-sidebar"))}
            className={`${base} text-slate-400 hover:text-white`}
            aria-label="More menu"
          >
            <Menu size={20} aria-hidden="true" />
            <span>More</span>
          </button>
        </li>
      </ul>
    </nav>
  );
}
