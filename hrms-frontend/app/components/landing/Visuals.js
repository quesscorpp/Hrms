import { Check, MapPin, Camera } from "lucide-react";

// Drawn pictures for the landing page. No image files are needed.
// Every picture shows sample data only.

const PEOPLE = {
  a: { skin: "#f1c9a5", hair: "#2b2118", shirt: "#0ea5e9", style: "short" },
  b: { skin: "#c68e63", hair: "#1a1410", shirt: "#6366f1", style: "long" },
  c: { skin: "#8d5a3b", hair: "#120d0a", shirt: "#10b981", style: "short" },
  d: { skin: "#e0ac84", hair: "#3b2a1e", shirt: "#f97316", style: "bun" },
  e: { skin: "#f1c9a5", hair: "#5b3a22", shirt: "#ec4899", style: "long" },
};

// A round, friendly person picture. id picks one of five looks (a to e).
export function Person({ id = "a", size = 40, className = "" }) {
  const p = PEOPLE[id] || PEOPLE.a;
  return (
    <svg
      viewBox="0 0 64 64"
      width={size}
      height={size}
      className={`shrink-0 rounded-full ${className}`}
      aria-hidden="true"
    >
      <circle cx="32" cy="32" r="32" fill="#16213f" />
      <path d="M8.8 54C12 46 21 42 32 42s20 4 23.2 12A32 32 0 0 1 8.8 54Z" fill={p.shirt} />
      <rect x="27" y="36" width="10" height="10" rx="4" fill={p.skin} />
      {p.style === "long" && (
        <path d="M19.5 28c-1-11 5-17 12.5-17s13.5 6 12.5 17v12c0 2-1.5 3-3 3h-1V30h-17v13h-1c-1.5 0-3-1-3-3Z" fill={p.hair} />
      )}
      {p.style === "bun" && <circle cx="32" cy="12" r="5" fill={p.hair} />}
      <circle cx="32" cy="27" r="11" fill={p.skin} />
      <circle cx="28" cy="27" r="1.2" fill="#1f2937" />
      <circle cx="36" cy="27" r="1.2" fill="#1f2937" />
      <path d="M29 32c1.5 1.5 4.5 1.5 6 0" fill="none" stroke="#1f2937" strokeWidth="1.2" strokeLinecap="round" />
      <path d="M20.5 27c-.5-9 4.5-14 11.5-14s12 5 11.5 14c-2.5-4.5-6.5-7-11.5-7s-9 2.5-11.5 7Z" fill={p.hair} />
    </svg>
  );
}

// ---------- Phone: check in with location ----------
export function PhoneCheckIn() {
  return (
    <div className="mx-auto w-[260px] rounded-[2.2rem] border border-white/15 bg-[#0d1428] p-2.5 shadow-2xl shadow-sky-900/30">
      <div className="overflow-hidden rounded-[1.7rem] bg-[#111833] pb-4">
        <div className="flex items-center justify-between px-4 pt-4">
          <div>
            <p className="text-[11px] text-slate-500">Good morning</p>
            <p className="text-sm font-semibold text-white">Karan</p>
          </div>
          <Person id="c" size={34} />
        </div>

        {/* map with the office area */}
        <div className="relative mx-4 mt-4 h-36 overflow-hidden rounded-2xl bg-[#0b1226]">
          <svg viewBox="0 0 220 144" className="absolute inset-0 h-full w-full">
            <path d="M0 100 L220 40 M60 0 L90 144 M150 0 L190 144 M0 30 L220 110" stroke="rgba(148,163,184,.16)" strokeWidth="6" />
            <circle cx="110" cy="72" r="46" fill="rgba(14,165,233,.12)" stroke="#38bdf8" strokeDasharray="4 4" />
          </svg>
          <MapPin size={26} className="absolute left-1/2 top-1/2 -translate-x-1/2 -translate-y-[85%] text-sky-400" />
        </div>

        <div className="mx-4 mt-3 flex items-center gap-2 rounded-xl bg-green-500/10 px-3 py-2 text-xs text-green-300">
          <Check size={14} strokeWidth={3} />
          You are inside the office area
        </div>

        <div className="mx-4 mt-3 flex items-center gap-3">
          <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-white/5 text-slate-400">
            <Camera size={18} />
          </div>
          <div className="flex h-11 flex-1 items-center justify-center rounded-full bg-sky-500 text-sm font-semibold text-white shadow-lg shadow-sky-500/25">
            Check in
          </div>
        </div>
      </div>
    </div>
  );
}

// ---------- Payslip ----------
const EARNINGS = [
  ["Basic", "30,000"],
  ["House rent allowance", "12,000"],
  ["Special allowance", "8,000"],
];
const DEDUCTIONS = [
  ["Provident fund", "3,600"],
  ["Professional tax", "200"],
  ["Income tax (TDS)", "1,200"],
];

function Lines({ title, rows, total }) {
  return (
    <div>
      <p className="text-xs font-medium text-slate-400">{title}</p>
      <ul className="mt-2 space-y-2 text-sm">
        {rows.map(([name, amount]) => (
          <li key={name} className="flex items-center justify-between gap-3 text-slate-300">
            <span>{name}</span>
            <span className="tabular-nums">{amount}</span>
          </li>
        ))}
      </ul>
      <p className="mt-3 flex items-center justify-between border-t border-white/10 pt-2 text-sm font-medium text-white">
        <span>Total</span>
        <span className="tabular-nums">{total}</span>
      </p>
    </div>
  );
}

export function PayslipCard() {
  return (
    <div className="mx-auto max-w-md rounded-2xl border border-white/10 bg-[#111833] p-6 shadow-2xl shadow-sky-900/20">
      <div className="flex items-start justify-between gap-3">
        <div className="flex items-center gap-3">
          <Person id="b" size={42} />
          <div>
            <p className="text-sm font-semibold text-white">Payslip</p>
            <p className="text-xs text-slate-500">November 2026</p>
          </div>
        </div>
        <span className="rounded-full bg-green-500/15 px-3 py-1 text-[11px] font-medium text-green-300">
          Approved
        </span>
      </div>

      <div className="mt-5 grid gap-6 sm:grid-cols-2">
        <Lines title="Earnings" rows={EARNINGS} total="50,000" />
        <Lines title="Deductions" rows={DEDUCTIONS} total="5,000" />
      </div>

      <div className="mt-5 flex items-center justify-between rounded-xl bg-green-500/10 px-4 py-3">
        <span className="text-sm text-green-200">Net pay</span>
        <span className="text-xl font-semibold tabular-nums text-green-300">₹45,000</span>
      </div>
    </div>
  );
}

// ---------- Leave approval flow ----------
const STEPS = [
  { who: "b", title: "Employee applies", text: "Casual leave, 2 days", chip: "Pending", chipStyle: "bg-yellow-500/15 text-yellow-300" },
  { who: "d", title: "Manager approves", text: "Sees it in Approvals", chip: "Approved", chipStyle: "bg-green-500/15 text-green-300" },
  { who: "a", title: "Balance updates", text: "Casual leave: 8 days to 6 days", chip: "Recorded", chipStyle: "bg-sky-500/15 text-sky-300" },
];

export function ApprovalFlow() {
  return (
    <div className="mx-auto max-w-md rounded-2xl border border-white/10 bg-[#111833] p-6 shadow-2xl shadow-sky-900/20">
      <ol className="relative space-y-4">
        <span className="absolute bottom-6 left-[21px] top-6 w-px bg-white/10" aria-hidden="true" />
        {STEPS.map((s) => (
          <li key={s.title} className="relative flex items-center gap-4">
            <Person id={s.who} size={42} className="relative ring-4 ring-[#111833]" />
            <div className="min-w-0 flex-1 rounded-xl bg-white/5 px-4 py-3">
              <p className="text-sm font-medium text-white">{s.title}</p>
              <p className="text-xs text-slate-400">{s.text}</p>
            </div>
            <span className={`hidden w-[76px] rounded-full px-2.5 py-1 text-center text-[11px] font-medium sm:inline-block ${s.chipStyle}`}>
              {s.chip}
            </span>
          </li>
        ))}
      </ol>
    </div>
  );
}

// ---------- Hiring board ----------
const BOARD = [
  { title: "Applied", dot: "bg-sky-400", people: [{ id: "e", name: "Ananya Rao", role: "Front-end developer" }, { id: "c", name: "Vikram Das", role: "Sales executive" }] },
  { title: "Interview", dot: "bg-orange-400", people: [{ id: "a", name: "Karan Mehta", role: "HR executive" }] },
  { title: "Offer", dot: "bg-green-400", people: [{ id: "d", name: "Meera Shah", role: "Accountant" }] },
];

export function MiniBoard() {
  return (
    <div className="rounded-2xl border border-white/10 bg-[#111833] p-4 shadow-2xl shadow-sky-900/20">
      <div className="grid grid-cols-3 gap-3">
        {BOARD.map((col) => (
          <div key={col.title} className="rounded-xl bg-white/5 p-2.5">
            <div className="mb-2.5 flex items-center justify-between px-1">
              <span className="flex items-center gap-1.5 text-xs font-medium text-slate-200">
                <span className={`h-2 w-2 rounded-full ${col.dot}`} />
                {col.title}
              </span>
              <span className="text-[11px] text-slate-500">{col.people.length}</span>
            </div>
            <div className="space-y-2">
              {col.people.map((p) => (
                <div key={p.name} className="rounded-lg border border-white/10 bg-[#0d1428] p-2">
                  <Person id={p.id} size={26} />
                  <p className="mt-1.5 truncate text-[11px] font-medium text-slate-100">{p.name}</p>
                  <p className="truncate text-[10px] text-slate-500">{p.role}</p>
                </div>
              ))}
              {col.title === "Offer" && (
                <div className="rounded-lg bg-green-500/15 py-1.5 text-center text-[10px] font-medium text-green-300">
                  Convert to employee
                </div>
              )}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
