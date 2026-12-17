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

  // No token = not logged in -> go to login (protects every page inside MainLayout,
  // including Tintu's pages; replaces Tintu's old Vite ProtectedRoute)
  useEffect(() => {
    // deferred one tick: React warns about setState called directly in an effect body
    queueMicrotask(() => {
      if (!localStorage.getItem("token")) router.replace("/login");
      else setAllowed(true);
    });
  }, [router]);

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

      <div className="relative min-w-0 md:ml-64">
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