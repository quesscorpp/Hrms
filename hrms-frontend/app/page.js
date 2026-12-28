
import Link from "next/link";
import {
  Building2,
  ArrowRight,
  Users,
  CalendarCheck,
  Clock3,
  ShieldCheck,
  TrendingUp,
  Check,
  Banknote,
  Briefcase,
  FolderCheck,
  Receipt,
  Laptop,
  DoorOpen,
  BarChart3,
  Landmark,
  UserCircle,
  Lock,
  Smartphone,
  X,
  ChevronDown,
  Mail,
  Phone,
} from "lucide-react";
import { poppins } from "./components/fonts";
import {
  Person,
  PhoneCheckIn,
  PayslipCard,
  ApprovalFlow,
  MiniBoard,
} from "./components/landing/Visuals";

export default function HomePage() {
  const navLinks = [
    { name: "Features", href: "#features" },
    { name: "How it works", href: "#how" },
    { name: "Why HRMS", href: "#why" },
    { name: "FAQ", href: "#faq" },
    { name: "Contact", href: "#contact" },
  ];

  const stats = [
    { value: "12", label: "HR modules in one place" },
    { value: "5", label: "Role-based logins" },
    { value: "3-step", label: "Approval workflow" },
    { value: "24/7", label: "Access anywhere" },
  ];

  const badges = [
    { icon: Lock, text: "Role-based access" },
    { icon: ShieldCheck, text: "Secure sign in" },
    { icon: Landmark, text: "PF, ESI and tax ready" },
  ];

  const features = [
    { icon: Users, title: "Employee Management", who: "HR", text: "Profiles, departments and joining details in one organised place." },
    { icon: Banknote, title: "Payroll Management", who: "HR, Finance", text: "Process, review and approve payroll, then publish payslips." },
    { icon: CalendarCheck, title: "Attendance Tracking", who: "Everyone", text: "Check-in with selfie, location check, shifts and regularization." },
    { icon: Clock3, title: "Leave Management", who: "Employee, Manager", text: "Employees apply, managers approve. No emails, no paperwork." },
    { icon: Briefcase, title: "Recruitment & Onboarding", who: "HR", text: "Track candidates and bring new joiners on board step by step." },
    { icon: UserCircle, title: "Employee Self-Service", who: "Employee", text: "Payslips, requests, documents and profile, all in one login." },
    { icon: FolderCheck, title: "Document Management", who: "HR, Employee", text: "Upload, scan and verify documents with a clear status." },
    { icon: Receipt, title: "Expense Claims", who: "Employee, Finance", text: "Claim, manager approval, finance approval. Every step is recorded." },
    { icon: Laptop, title: "Asset Management", who: "HR, Employee", text: "Know which laptop or device is with whom, and confirm handover." },
    { icon: DoorOpen, title: "Offboarding", who: "HR, Employee", text: "Exit checklist and clearance so nothing is missed when someone leaves." },
    { icon: BarChart3, title: "Reports & Analytics", who: "HR, Finance", text: "Clear summaries that help the team make quick, informed decisions." },
    { icon: Landmark, title: "Statutory Compliance", who: "HR, Finance", text: "PF, ESI and professional tax settings kept in one place." },
  ];

  const showcase = [
    {
            title: "Check in with a selfie and location",
      text: "Employees check in with a selfie, and the location check confirms they are at the office. Shifts, late marks and corrections are handled in the same place.",
      points: [
        "Location check against the office area",
        "Shifts and late marks tracked for you",
        "Regularization requests approved by the manager",
      ],
      visual: <PhoneCheckIn />,
    },
    {
      title: "Payroll you can review before it goes out",
      text: "HR processes the month as a draft, checks every line, then approves and locks it. Employees open their payslip and see earnings, deductions and net pay.",
      points: [
        "Draft, review, approve and lock",
        "PF, ESI and tax settings in one place",
        "A payslip for every employee, every month",
      ],
      visual: <PayslipCard />,
    },
    {
      title: "Leave without the email chains",
      text: "The employee applies online, the manager approves or rejects it, and the balance updates by itself. Every step is recorded with who and when.",
      points: [
        "Balance checked before approval",
        "Team calendar shows who is away",
        "One holiday calendar for the company",
      ],
      visual: <ApprovalFlow />,
    },
    {
      title: "Hire and onboard on one board",
      text: "Drag candidates from Applied to Offer, then turn the selected candidate into an employee record with one click.",
      points: [
        "Drag candidates between stages",
        "Resume and contact details on each card",
        "Convert to employee at the Offer stage",
      ],
      visual: <MiniBoard />,
    },
  ];

  const roles = [
    { id: "b", name: "Super Admin", text: "Sets up the organization, adds users and controls feature switches." },
    { id: "d", name: "HR Admin", text: "Manages employees, onboarding, documents, recruitment and attendance." },
    { id: "c", name: "Finance Admin", text: "Runs payroll, salary structure, expense claims and reports." },
    { id: "a", name: "Manager", text: "Approves team leave, overtime and regularization, and sees the team calendar." },
    { id: "e", name: "Employee", text: "Checks in, applies for leave, claims expenses and opens payslips." },
  ];

  const steps = [
    { no: "1", title: "Sign in", text: "Log in with your work email. You see only what your role allows." },
    { no: "2", title: "Set up your team", text: "Add employees, shifts and leave policies." },
    { no: "3", title: "Track daily work", text: "Attendance, leave and requests flow in automatically." },
    { no: "4", title: "Process payroll", text: "Review the draft, approve it and lock the month." },
    { no: "5", title: "Share and report", text: "Employees see payslips. HR gets reports." },
  ];

  const why = [
    "One place for every HR task",
    "Role-based access for 5 kinds of users",
    "Every approval is recorded with who and when",
    "Works on mobile and on desktop",
    "Light and dark theme",
    "Payroll with PF, ESI and tax settings",
  ];

  const compare = [
    ["Employee records", "Many files, many versions", "One secure record"],
    ["Leave approval", "Email and phone calls", "Apply and approve online"],
    ["Attendance", "Manual registers", "Check-in with location"],
    ["Payroll", "Formulas that break", "Draft, review, approve, lock"],
    ["Who changed what", "Nobody knows", "Recorded with name and time"],
    ["Access control", "Anyone with the file", "Role-based login"],
  ];

  const faqs = [
    { q: "What is HRMS?", a: "A Human Resource Management System keeps employee records, attendance, leave, payroll and requests in one application, so the HR team does not work from separate spreadsheets." },
    { q: "Who can use it?", a: "Super Admin, HR Admin, Finance Admin, Managers and Employees. Each person logs in and sees only the pages that belong to their role." },
    { q: "How does leave approval work?", a: "The employee applies online. The manager sees it in Approvals and approves or rejects it. The balance updates automatically." },
    { q: "How are expense claims approved?", a: "In three steps: the claim is made, the manager approves it, then Finance approves it. A person cannot approve their own claim." },
    { q: "Can employees see their payslips?", a: "Yes. After payroll is approved, employees open My Payslips and see their earnings, deductions and net pay." },
    { q: "Does it work on a phone?",  a: "Yes. The pages adjust to mobile screens. Check-in asks for camera and location permission, and location needs a secure (HTTPS) address." },
  ];

  return (
    <main
      className={`${poppins.className} min-h-screen scroll-smooth bg-[#0b1020] text-slate-300`}
    >
      {/* ================= NAVBAR ================= */}
      <header className="sticky top-0 z-50 border-b border-white/10 bg-[#0b1020]/90 backdrop-blur">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-5">
          <Link href="/" className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-sky-500 text-white">
              <Building2 size={19} />
            </div>
            <span className="text-lg font-semibold text-white">HRMS</span>
          </Link>

          <nav aria-label="Page sections" className="hidden items-center gap-7 md:flex">
            {navLinks.map((link) => (
              <a
                key={link.name}
                href={link.href}
                className="text-sm text-slate-400 transition hover:text-white"
              >
                {link.name}
              </a>
            ))}
          </nav>

          <Link
            href="/login"
            className="rounded-full bg-sky-500 px-5 py-2 text-sm font-medium text-white transition hover:bg-sky-400"
          >
            Login
          </Link>
        </div>
      </header>

      {/* ================= HERO ================= */}
      <section className="relative overflow-hidden">
        <div className="pointer-events-none absolute -top-32 left-1/2 h-[420px] w-[720px] -translate-x-1/2 rounded-full bg-sky-600/20 blur-3xl" />
        <div className="pointer-events-none absolute right-0 top-40 h-72 w-72 rounded-full bg-indigo-600/10 blur-3xl" />
        <div className="pointer-events-none absolute inset-0 opacity-[0.06] [background-image:linear-gradient(to_right,#fff_1px,transparent_1px),linear-gradient(to_bottom,#fff_1px,transparent_1px)] [background-size:48px_48px] [mask-image:radial-gradient(ellipse_at_center,black,transparent_75%)]" />

        <div className="relative mx-auto grid max-w-6xl items-center gap-10 px-5 py-12 md:py-16 lg:grid-cols-[1fr_1.2fr] lg:gap-12">
          <div className="fade-up">
            <span className="inline-flex items-center gap-2 rounded-full border border-sky-500/30 bg-sky-500/10 px-3.5 py-1 text-xs font-medium text-sky-300">
              <span className="h-1.5 w-1.5 rounded-full bg-sky-400" />
              Human Resource Management System
            </span>

            <h1 className="mt-4 text-3xl font-semibold leading-tight tracking-tight text-white sm:text-4xl lg:text-[2.75rem]">
              Run your HR work{" "}
              <span className="bg-gradient-to-r from-sky-400 to-indigo-400 bg-clip-text text-transparent">
                without the chaos
              </span>
            </h1>

            <p className="mt-4 max-w-lg text-[15px] leading-relaxed text-slate-400">
              Employees, attendance, leave, payroll and requests, all managed
              from one clean dashboard. Less paperwork for the HR team, more
              time for people.
            </p>

            <div className="mt-6 flex flex-wrap items-center gap-3">
              <Link
                href="/login"
                className="flex items-center gap-2 rounded-full bg-sky-500 px-6 py-2.5 text-sm font-medium text-white shadow-lg shadow-sky-500/25 transition hover:-translate-y-0.5 hover:bg-sky-400"
              >
                Get Started
                <ArrowRight size={17} />
              </Link>

              <a
                href="#features"
                className="rounded-full border border-white/15 px-6 py-2.5 text-sm font-medium text-slate-200 transition hover:-translate-y-0.5 hover:bg-white/5"
              >
                See features
              </a>
            </div>

            <ul className="mt-6 flex flex-wrap gap-2.5">
              {badges.map((b) => {
                const Icon = b.icon;
                return (
                  <li
                    key={b.text}
                    className="flex items-center gap-2 rounded-full border border-white/10 bg-white/[0.04] px-3.5 py-1.5 text-xs text-slate-300"
                  >
                    <Icon size={14} className="text-sky-400" />
                    {b.text}
                  </li>
                );
              })}
            </ul>

            <div className="mt-7 flex items-center gap-3">
              <div className="flex -space-x-2">
                {["a", "b", "c", "d", "e"].map((id) => (
                  <Person key={id} id={id} size={36} className="ring-2 ring-[#0b1020]" />
                ))}
              </div>
              <p className="text-sm text-slate-400">Five roles. One login each.</p>
            </div>
          </div>

          {/* Right: dashboard preview card */}
          <div className="relative fade-up lg:pl-4">
            <div className="rounded-2xl border border-white/10 bg-[#111833] p-5 shadow-2xl shadow-sky-900/20 ring-1 ring-sky-500/10 transition duration-300 hover:-translate-y-1 hover:shadow-sky-500/20 md:p-6">
              {/* window dots */}
              <div className="mb-4 flex items-center gap-1.5">
                <span className="h-2.5 w-2.5 rounded-full bg-red-400/80" />
                <span className="h-2.5 w-2.5 rounded-full bg-yellow-400/80" />
                <span className="h-2.5 w-2.5 rounded-full bg-green-400/80" />
                <span className="ml-3 text-xs text-slate-500">
                  HR Dashboard · sample data
                </span>
              </div>

              {/* mini stats */}
              <div className="grid grid-cols-3 gap-3">
                {[
                  { label: "Present", value: "105", color: "text-green-400" },
                  { label: "On leave", value: "10", color: "text-orange-400" },
                  { label: "Absent", value: "5", color: "text-red-400" },
                ].map((item) => (
                  <div
                    key={item.label}
                    className="rounded-xl bg-white/5 p-3"
                  >
                    <p className="text-[11px] text-slate-500">{item.label}</p>
                    <p className={`mt-1 text-2xl font-semibold ${item.color}`}>
                      {item.value}
                    </p>
                  </div>
                ))}
              </div>

              {/* donut chart + weekly bars */}
              <div className="mt-4 grid gap-4 sm:grid-cols-[auto_1fr]">
                {/* donut: 105 present, 10 on leave, 5 absent = 120 people */}
                <div className="flex items-center gap-4 rounded-xl bg-white/5 p-4 sm:flex-col sm:justify-center">
                  <div className="relative h-36 w-36 shrink-0 md:h-40 md:w-40">
                    <svg viewBox="0 0 100 100" className="h-full w-full -rotate-90">
                      <circle cx="50" cy="50" r="40" fill="none" stroke="rgba(255,255,255,0.08)" strokeWidth="12" />
                      <circle cx="50" cy="50" r="40" fill="none" stroke="#4ade80" strokeWidth="12"
                        strokeDasharray="219.9 251.3" strokeDashoffset="0" />
                      <circle cx="50" cy="50" r="40" fill="none" stroke="#fb923c" strokeWidth="12"
                        strokeDasharray="20.9 251.3" strokeDashoffset="-219.9" />
                      <circle cx="50" cy="50" r="40" fill="none" stroke="#f87171" strokeWidth="12"
                        strokeDasharray="10.5 251.3" strokeDashoffset="-240.8" />
                    </svg>
                    <div className="absolute inset-0 flex flex-col items-center justify-center">
                      <span className="text-2xl font-semibold text-white md:text-3xl">87.5%</span>
                      <span className="text-[11px] text-slate-400">Present today</span>
                    </div>
                  </div>
                  <ul className="space-y-1.5 text-xs text-slate-300">
                    <li className="flex items-center gap-2"><span className="h-2.5 w-2.5 rounded-full bg-green-400" />Present 105</li>
                    <li className="flex items-center gap-2"><span className="h-2.5 w-2.5 rounded-full bg-orange-400" />On leave 10</li>
                    <li className="flex items-center gap-2"><span className="h-2.5 w-2.5 rounded-full bg-red-400" />Absent 5</li>
                  </ul>
                </div>

                {/* weekly bars */}
                <div className="flex flex-col rounded-xl bg-white/5 p-4">
                  <p className="mb-3 text-xs text-slate-400">Weekly attendance</p>
                  <div className="flex min-h-[8rem] flex-1 items-end gap-2">
                    {[60, 80, 70, 90, 85, 40, 30].map((h, i) => (
                      <div
                        key={i}
                        className="flex-1 rounded-t bg-gradient-to-t from-sky-600 to-sky-400 transition hover:from-sky-500 hover:to-sky-300"
                        style={{ height: `${h}%` }}
                      />
                    ))}
                  </div>
                  <div className="mt-2 flex justify-between text-[10px] text-slate-500">
                    {["M", "T", "W", "T", "F", "S", "S"].map((d, i) => (
                      <span key={i} className="flex-1 text-center">
                        {d}
                      </span>
                    ))}
                  </div>
                </div>
              </div>

              {/* mini list */}
              <div className="mt-4 space-y-2">
                {[
                  { name: "Rahul Kumar", info: "Checked in · 09:12 AM" },
                  { name: "Priya Singh", info: "Checked in · 09:05 AM" },
                ].map((row) => (
                  <div
                    key={row.name}
                    className="flex items-center gap-3 rounded-lg bg-white/5 px-3 py-2"
                  >
                    <div className="flex h-7 w-7 items-center justify-center rounded-full bg-sky-500/20 text-xs font-semibold text-sky-300">
                      {row.name.charAt(0)}
                    </div>
                    <div>
                      <p className="text-xs font-medium text-slate-200">
                        {row.name}
                      </p>
                      <p className="text-[10px] text-slate-500">{row.info}</p>
                    </div>
                  </div>
                ))}
              </div>
            </div>

            {/* floating badge */}
            <div className="absolute -right-3 -top-5 hidden items-center gap-3 rounded-xl border border-white/10 bg-[#0f1630] px-4 py-3 shadow-xl transition duration-300 hover:-translate-y-1 hover:border-green-400/40 hover:shadow-green-500/10 sm:flex">
              <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-green-500/15 text-green-400">
                <TrendingUp size={18} />
              </div>
              <div>
                <p className="text-sm font-semibold text-white">87.5%</p>
                <p className="text-[11px] text-slate-500">Attendance today</p>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* ================= STATS STRIP ================= */}
      <section className="border-y border-white/10 bg-white/[0.03]">
        <div className="mx-auto grid max-w-6xl grid-cols-2 gap-6 px-5 py-8 md:grid-cols-4">
          {stats.map((item) => (
            <div key={item.label} className="rounded-xl border border-transparent px-3 py-4 text-center transition duration-300 hover:-translate-y-1 hover:border-sky-500/30 hover:bg-white/[0.05] hover:shadow-lg hover:shadow-sky-500/10">
              <p className="bg-gradient-to-r from-sky-300 to-indigo-300 bg-clip-text text-2xl font-semibold text-transparent md:text-3xl">
                {item.value}
              </p>
              <p className="mt-1 text-sm text-slate-500">{item.label}</p>
            </div>
          ))}
        </div>
      </section>

      {/* ================= WHAT IS HRMS ================= */}
      <section className="mx-auto max-w-3xl px-5 pt-14 text-center md:pt-16">
        <p className="text-xs font-semibold uppercase tracking-widest text-sky-400">
          What is HRMS?
        </p>
        <h2 className="mt-2 text-2xl font-semibold text-white md:text-3xl">
          Everything about your people, in one system
        </h2>
        <p className="mt-3 text-sm leading-relaxed text-slate-400">
          A Human Resource Management System connects employee records,
          attendance, leave and payroll. Approved attendance and leave flow
          straight into payroll, so the HR team stops copying numbers between
          spreadsheets.
        </p>
      </section>

      {/* ================= PRODUCT SHOWCASE ================= */}
      <section
        id="product"
        className="mx-auto max-w-6xl scroll-mt-20 space-y-16 px-5 pt-14 md:space-y-24 md:pt-20"
      >
        {showcase.map((item, i) => (
          <div
            key={item.title}
            className="grid items-center gap-10 lg:grid-cols-2 lg:gap-16"
          >
            <div className={i % 2 === 1 ? "lg:order-2" : ""}>
              <h2 className="text-2xl font-semibold leading-snug text-white md:text-3xl">
                {item.title}
              </h2>
              <p className="mt-3 max-w-md text-[15px] leading-relaxed text-slate-400">
                {item.text}
              </p>
              <ul className="mt-5 space-y-2.5">
                {item.points.map((point) => (
                  <li key={point} className="flex items-start gap-3 text-sm text-slate-300">
                    <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-green-500/15 text-green-400">
                      <Check size={12} strokeWidth={3} />
                    </span>
                    {point}
                  </li>
                ))}
              </ul>
            </div>

            <div className="relative">
              <div className="pointer-events-none absolute inset-0 m-auto h-3/4 w-3/4 rounded-full bg-sky-600/15 blur-3xl" />
              <div className="relative" aria-hidden="true">
                {item.visual}
              </div>
              <p className="relative mt-3 text-center text-[11px] text-slate-600">
                Sample data for illustration
              </p>
            </div>
          </div>
        ))}
      </section>

      {/* ================= FEATURES ================= */}
      <section id="features" className="mx-auto max-w-6xl scroll-mt-20 px-5 py-14 md:py-16">
        <div className="mx-auto mb-10 max-w-xl text-center">
          <p className="text-xs font-semibold uppercase tracking-widest text-sky-400">
            Features
          </p>
          <h2 className="mt-2 text-2xl font-semibold text-white md:text-3xl">
            Everything your HR team needs
          </h2>
          <p className="mt-2 text-sm text-slate-400">
            Simple tools for the daily work, all in one place.
          </p>
        </div>

        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {features.map((item) => {
            const Icon = item.icon;
            return (
              <div
                key={item.title}
                className="group rounded-2xl border border-white/10 bg-white/[0.04] p-5 transition duration-300 hover:-translate-y-1 hover:border-sky-500/40 hover:bg-white/[0.07] hover:shadow-lg hover:shadow-sky-500/10"
              >
                <div className="mb-4 flex h-11 w-11 items-center justify-center rounded-xl bg-sky-500/10 text-sky-400 transition group-hover:bg-sky-500 group-hover:text-white">
                  <Icon size={20} />
                </div>
                <h3 className="text-base font-semibold text-white">{item.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-slate-400">{item.text}</p>
                <p className="mt-3 text-[11px] font-medium uppercase tracking-wide text-sky-400/80">
                  Used by: {item.who}
                </p>
              </div>
            );
          })}
        </div>
      </section>

      {/* ================= ROLES ================= */}
      <section id="roles" className="mx-auto max-w-6xl scroll-mt-20 px-5 pb-14 md:pb-16">
        <div className="mx-auto mb-10 max-w-xl text-center">
          <h2 className="text-2xl font-semibold text-white md:text-3xl">
            Everyone gets the pages they need
          </h2>
          <p className="mt-2 text-sm text-slate-400">
            Each person logs in and sees only what belongs to their role.
          </p>
        </div>

        <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
          {roles.map((r) => (
            <li
              key={r.name}
              className="rounded-2xl border border-white/10 bg-white/[0.04] p-5 text-center transition duration-300 hover:border-sky-500/40 hover:bg-white/[0.07]"
            >
              <Person id={r.id} size={64} className="mx-auto ring-2 ring-sky-500/30" />
              <h3 className="mt-4 text-base font-semibold text-white">{r.name}</h3>
              <p className="mt-2 text-sm leading-relaxed text-slate-400">{r.text}</p>
            </li>
          ))}
        </ul>
      </section>

      {/* ================= HOW IT WORKS ================= */}
      <section id="how" className="scroll-mt-20 border-y border-white/10 bg-white/[0.03]">
        <div className="mx-auto max-w-6xl px-5 py-14 md:py-16">
          <div className="mx-auto mb-10 max-w-xl text-center">
            <p className="text-xs font-semibold uppercase tracking-widest text-sky-400">
              How it works
            </p>
            <h2 className="mt-2 text-2xl font-semibold text-white md:text-3xl">
              Up and running in five steps
            </h2>
          </div>

          <ol className="grid gap-5 sm:grid-cols-2 lg:grid-cols-5">
            {steps.map((step) => (
              <li
                key={step.no}
                className="relative rounded-2xl border border-white/10 bg-[#0d1428] p-5 transition duration-300 hover:-translate-y-1 hover:border-sky-500/40"
              >
                <span className="flex h-9 w-9 items-center justify-center rounded-full bg-sky-500 text-sm font-semibold text-white">
                  {step.no}
                </span>
                <h3 className="mt-4 text-base font-semibold text-white">{step.title}</h3>
                <p className="mt-2 text-sm text-slate-400">{step.text}</p>
              </li>
            ))}
          </ol>
        </div>
      </section>

      {/* ================= WHY HRMS + COMPARISON ================= */}
      <section id="why" className="mx-auto max-w-6xl scroll-mt-20 px-5 py-14 md:py-16">
        <div className="grid gap-10 lg:grid-cols-2">
          <div>
            <p className="text-xs font-semibold uppercase tracking-widest text-sky-400">
              Why choose HRMS
            </p>
            <h2 className="mt-2 text-2xl font-semibold text-white md:text-3xl">
              Built for how HR teams really work
            </h2>
            <ul className="mt-6 grid gap-3 sm:grid-cols-2">
              {why.map((point) => (
                <li
                  key={point}
                  className="flex items-start gap-3 rounded-xl border border-white/10 bg-white/[0.04] p-4 text-sm text-slate-300"
                >
                  <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-green-500/15 text-green-400">
                    <Check size={12} strokeWidth={3} />
                  </span>
                  {point}
                </li>
              ))}
            </ul>
          </div>

          <div>
            <p className="text-xs font-semibold uppercase tracking-widest text-sky-400">
              HRMS vs spreadsheets
            </p>
            <h2 className="mt-2 text-2xl font-semibold text-white md:text-3xl">
              See the difference
            </h2>
            <div className="mt-6 overflow-hidden rounded-2xl border border-white/10">
              <table className="w-full text-left text-sm">
                <thead className="bg-white/[0.06] text-xs uppercase tracking-wide text-slate-400">
                  <tr>
                    <th scope="col" className="px-4 py-3 font-medium">Task</th>
                    <th scope="col" className="px-4 py-3 font-medium">Spreadsheets</th>
                    <th scope="col" className="px-4 py-3 font-medium text-sky-300">HRMS</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-white/10">
                  {compare.map(([task, old, now]) => (
                    <tr key={task} className="transition hover:bg-white/[0.04]">
                      <th scope="row" className="px-4 py-3 font-medium text-slate-200">{task}</th>
                      <td className="px-4 py-3 text-slate-400">
                        <span className="flex items-start gap-2">
                          <X size={14} className="mt-0.5 shrink-0 text-red-400" />
                          {old}
                        </span>
                      </td>
                      <td className="px-4 py-3 text-slate-200">
                        <span className="flex items-start gap-2">
                          <Check size={14} className="mt-0.5 shrink-0 text-green-400" />
                          {now}
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </section>

      {/* ================= FAQ ================= */}
      <section id="faq" className="scroll-mt-20 border-y border-white/10 bg-white/[0.03]">
        <div className="mx-auto max-w-3xl px-5 py-14 md:py-16">
          <div className="mb-8 text-center">
            <p className="text-xs font-semibold uppercase tracking-widest text-sky-400">FAQ</p>
            <h2 className="mt-2 text-2xl font-semibold text-white md:text-3xl">
              Questions people ask
            </h2>
          </div>

          <div className="space-y-3">
            {faqs.map((f) => (
              <details
                key={f.q}
                className="group rounded-xl border border-white/10 bg-[#0d1428] px-5 py-4 transition open:border-sky-500/40"
              >
                <summary className="flex cursor-pointer list-none items-center justify-between gap-4 text-sm font-medium text-white [&::-webkit-details-marker]:hidden">
                  {f.q}
                  <ChevronDown
                    size={18}
                    className="shrink-0 text-sky-400 transition group-open:rotate-180"
                  />
                </summary>
                <p className="mt-3 text-sm leading-relaxed text-slate-400">{f.a}</p>
              </details>
            ))}
          </div>
        </div>
      </section>

      {/* ================= CTA ================= */}
      <section id="contact" className="mx-auto max-w-6xl scroll-mt-20 px-5 py-14 md:py-16">
        <div className="relative overflow-hidden rounded-3xl bg-gradient-to-br from-sky-600 to-indigo-700 px-6 py-10 text-center">
          <div className="pointer-events-none absolute -right-16 -top-16 h-56 w-56 rounded-full bg-white/10 blur-2xl" />
          <div className="pointer-events-none absolute -bottom-20 -left-10 h-56 w-56 rounded-full bg-white/10 blur-2xl" />

          <h2 className="relative text-2xl font-semibold text-white md:text-3xl">
            Ready to simplify your HR work?
          </h2>
          <p className="relative mx-auto mt-3 max-w-md text-sky-100">
            Sign in and see your workforce summary in seconds.
          </p>

          <Link
            href="/login"
            className="relative mt-6 inline-flex items-center gap-2 rounded-full bg-white px-7 py-2.5 text-sm font-semibold text-sky-700 transition hover:-translate-y-0.5 hover:bg-sky-50"
          >
            Login to HRMS
            <ArrowRight size={17} />
          </Link>
        </div>
      </section>

      {/* ================= FOOTER ================= */}
      <footer className="border-t border-white/10">
        <div className="mx-auto grid max-w-6xl gap-8 px-5 py-10 text-sm sm:grid-cols-2 lg:grid-cols-3">
          <div>
            <div className="flex items-center gap-2">
              <div className="flex h-8 w-8 items-center justify-center rounded-md bg-sky-500 text-white">
                <Building2 size={16} />
              </div>
              <span className="text-base font-semibold text-white">HRMS</span>
            </div>
            <p className="mt-3 max-w-xs text-slate-500">
              One place for employees, attendance, leave and payroll.
            </p>
          </div>

          <div>
            <p className="font-semibold text-slate-200">Explore</p>
            <ul className="mt-3 space-y-2 text-slate-500">
              {navLinks.map((l) => (
                <li key={l.name}>
                  <a href={l.href} className="transition hover:text-white">
                    {l.name}
                  </a>
                </li>
              ))}
              <li>
                <Link href="/login" className="transition hover:text-white">
                  Login
                </Link>
              </li>
            </ul>
          </div>

          <div>
            <p className="font-semibold text-slate-200">Contact</p>
            <ul className="mt-3 space-y-2 text-slate-500">
              <li className="flex items-center gap-2">
                <Mail size={14} className="text-sky-400" />
                hr@yourcompany.com
              </li>
              <li className="flex items-center gap-2">
                <Phone size={14} className="text-sky-400" />
                +91 00000 00000
              </li>
              <li className="flex items-center gap-2">
                <Smartphone size={14} className="text-sky-400" />
                Works on mobile and desktop
              </li>
            </ul>
          </div>
        </div>

        <div className="border-t border-white/10 px-5 py-4 text-center text-xs text-slate-500">
          © 2026 HRMS. All rights reserved.
        </div>
      </footer>
    </main>
  );
}
