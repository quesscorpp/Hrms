"use client";

import { useEffect, useState } from "react";
import { usePathname, useRouter } from "next/navigation";
import Sidebar from "./Sidebar";
import Header from "./Header";
import { poppins } from "./fonts";
import { ToastProvider } from "./features/ToastProvider.jsx";
import ErrorBoundary from "./common/ErrorBoundary";
import BottomNav from "./BottomNav";

export default function MainLayout({ children }) {
  const router = useRouter();
  const pathname = usePathname();
  const [allowed, setAllowed] = useState(false);
  const [menuOpen, setMenuOpen] = useState(true); // width of the side menu: wide (open) or icons only

  // No token = not logged in -> go to login (protects every page inside MainLayout,
  // including Tintu's pages; replaces Tintu's old Vite ProtectedRoute)
  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      if (!localStorage.getItem("token")) router.replace("/login");
      else setAllowed(true);
    });
  }, [router]);

  // Back button after logout: the browser can show the old page from its memory without
  // running the check above again. This runs the check every time a page is shown.
  useEffect(() => {
    const onShow = (event) => {
      if (event.persisted && !localStorage.getItem("token")) {
        window.location.replace(new URL("/login", window.location.origin).href);
      }
    };
    window.addEventListener("pageshow", onShow);
    return () => window.removeEventListener("pageshow", onShow);
  }, []);

  // the side menu tells us when it is collapsed / expanded
  useEffect(() => {
    const onState = (e) => setMenuOpen(Boolean(e.detail?.open));
    window.addEventListener("hrms:sidebar-state", onState);
    return () => window.removeEventListener("hrms:sidebar-state", onState);
  }, []);

  if (!allowed) return null;

  return (
    <ToastProvider>
    <div
      className={`${poppins.className} themed relative min-h-screen overflow-x-hidden bg-[#0b1020] text-slate-200`}
    >
      <style>{`
        @keyframes pageFade {
          from { opacity: 0; transform: translateY(12px); }
          to   { opacity: 1; transform: translateY(0); }
        }
        .page-fade { animation: pageFade 0.5s ease-out both; }
        /* T-43 phones: wide tables scroll sideways inside the page instead of breaking the layout */
        @media (max-width: 767px) {
          main table { display: block; max-width: 100%; overflow-x: auto; -webkit-overflow-scrolling: touch; white-space: nowrap; }
          main { overflow-x: hidden; }
        }
      `}</style>

      {/* background glow */}
      <div className="pointer-events-none fixed -right-40 top-0 h-[500px] w-[500px] rounded-full bg-sky-600/10 blur-3xl" />

      <a href="#main-content" className="skip-link">Skip to main content</a>
      <Sidebar />

      <div className={`relative min-w-0 transition-[margin] duration-300 ${menuOpen ? "md:ml-64" : "md:ml-20"}`}>
        <Header />
        <main id="main-content" tabIndex={-1} className="page-fade min-w-0 p-4 pb-24 md:p-8">
          <ErrorBoundary resetKey={pathname}>{children}</ErrorBoundary>
        </main>
      </div>
      <BottomNav />
    </div>
    </ToastProvider>
  );
}