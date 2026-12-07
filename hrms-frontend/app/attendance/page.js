
"use client";

import { useState, useEffect, useRef, useMemo } from "react";
import { useRouter } from "next/navigation";
import MainLayout from "../components/MainLayout";
import AttendanceFilters from "../components/AttendanceFilters";
import AttendanceTable from "../components/AttendanceTable";
import AttendanceCalendar from "../components/AttendanceCalendar"; // S-40
import {
  Users,
  UserCheck,
  Clock,
  UserX,
  AlertCircle,
} from "lucide-react";
import {
  getAttendance,
  defaultRange,
  daysBetween,
} from "@/services/attendanceService";

const ALLOWED_ROLES = ["SUPER_ADMIN", "HR_ADMIN"];
const MAX_DAYS = 93;

const emptyFilters = () => ({
  search: "",
  department: "",
  status: "",
  ...defaultRange(),
});

export default function AttendancePage() {
  const router = useRouter();

  const [allowed, setAllowed] = useState(false);
  const [authChecked, setAuthChecked] = useState(false);
  const [filters, setFilters] = useState(emptyFilters);
  const [records, setRecords] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [view, setView] = useState("table"); // S-40: "table" | "calendar"

  const latestRequest = useRef(0);

  // Check the logged-in user's role.
  useEffect(() => {
    let active = true;

    const checkAccess = async () => {
      await Promise.resolve();

      try {
        const user = JSON.parse(
          localStorage.getItem("user") || "{}"
        );

        if (!active) return;

        if (ALLOWED_ROLES.includes(user.role)) {
          setAllowed(true);
        } else {
          router.replace("/dashboard");
        }
      } catch {
        router.replace("/login");
      } finally {
        if (active) setAuthChecked(true);
      }
    };

    checkAccess();

    return () => {
      active = false;
    };
  }, [router]);

  const { from, to } = filters;

  let rangeError = "";

  if (!from || !to) {
    rangeError = "Please choose both dates.";
  } else if (from > to) {
    rangeError =
      "The start date must be before the end date.";
  } else if (daysBetween(from, to) > MAX_DAYS) {
    rangeError =
      `Please choose a range of ${MAX_DAYS} days or less.`;
  }

  // Load attendance records from the backend.
  useEffect(() => {
    if (!allowed || rangeError) return;

    let active = true;
    const requestId = ++latestRequest.current;

    const loadAttendance = async () => {
      await Promise.resolve();

      if (!active) return;

      setLoading(true);
      setError("");

      try {
        const data = await getAttendance({ from, to });

        if (
          active &&
          requestId === latestRequest.current
        ) {
          setRecords(data);
        }
      } catch (err) {
        if (
          active &&
          requestId === latestRequest.current
        ) {
          setRecords([]);
          setError(
            err.message || "Could not load attendance"
          );
        }
      } finally {
        if (
          active &&
          requestId === latestRequest.current
        ) {
          setLoading(false);
        }
      }
    };

    loadAttendance();

    return () => {
      active = false;
    };
  }, [allowed, from, to, rangeError]);

  const departments = useMemo(
    () =>
      [
        ...new Set(
          records
            .map((record) => record.department)
            .filter(
              (department) =>
                department && department !== "-"
            )
        ),
      ].sort(),
    [records]
  );

  const filtered = useMemo(() => {
    const query = filters.search.trim().toLowerCase();

    return records.filter((record) => {
      if (
        filters.department &&
        record.department !== filters.department
      ) {
        return false;
      }

      if (
        filters.status &&
        record.status !== filters.status
      ) {
        return false;
      }

      if (
        query &&
        !record.employeeName
          .toLowerCase()
          .includes(query) &&
        !record.employeeCode
          .toLowerCase()
          .includes(query)
      ) {
        return false;
      }

      return true;
    });
  }, [
    records,
    filters.department,
    filters.status,
    filters.search,
  ]);

  const count = (status) =>
    filtered.filter(
      (record) => record.status === status
    ).length;

  const cards = [
    {
      label: "Total Records",
      value: filtered.length,
      icon: Users,
      iconStyle: "bg-sky-500/15 text-sky-400",
    },
    {
      label: "Present",
      value: count("PRESENT"),
      icon: UserCheck,
      iconStyle: "bg-green-500/15 text-green-400",
    },
    {
      label: "Late",
      value: count("LATE"),
      icon: Clock,
      iconStyle: "bg-orange-500/15 text-orange-400",
    },
    {
      label: "Absent",
      value: count("ABSENT"),
      icon: UserX,
      iconStyle: "bg-red-500/15 text-red-400",
    },
  ];

  if (!authChecked || !allowed) return null;

  return (
    <MainLayout>
      <div className="mb-8">
        <h1 className="inline-block border-b-[3px] border-green-500 pb-1 text-2xl font-medium text-slate-100 md:text-3xl">
          Attendance History
        </h1>

        <p className="mt-3 text-sm text-slate-400">
          Check-in, check-out and working hours of all employees.
        </p>
      </div>

      {error && (
        <div className="mb-5 flex items-center gap-3 rounded-xl border border-red-500/30 bg-red-500/10 px-4 py-3 text-sm text-red-300">
          <AlertCircle size={16} className="shrink-0" />
          {error}
        </div>
      )}

      <div className="mb-6 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {cards.map((item) => {
          const Icon = item.icon;

          return (
            <div
              key={item.label}
              className="flex items-center justify-between rounded-2xl border border-white/10 bg-white/5 p-5"
            >
              <div>
                <p className="text-sm text-slate-400">
                  {item.label}
                </p>

                <p className="mt-1 text-3xl font-semibold text-slate-100">
                  {loading ? "..." : item.value}
                </p>
              </div>

              <div className={`rounded-xl p-3 ${item.iconStyle}`}>
                <Icon size={22} />
              </div>
            </div>
          );
        })}
      </div>

      <AttendanceFilters
        filters={filters}
        setFilters={setFilters}
        departments={departments}
        rangeError={rangeError}
      />

      {/* S-40 Table / Calendar switch */}
      <div className="mb-4 inline-flex rounded-full bg-slate-800/60 p-1 text-sm">
        {[["table", "Table"], ["calendar", "Calendar"]].map(([key, label]) => (
          <button
            key={key}
            onClick={() => setView(key)}
            className={`rounded-full px-5 py-1.5 transition ${
              view === key ? "bg-sky-500 text-white" : "text-slate-300 hover:text-white"
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {view === "table" ? (
        <AttendanceTable records={filtered} loading={loading} />
      ) : (
        <AttendanceCalendar
          month={from ? from.slice(0, 7) : defaultRange().from.slice(0, 7)}
          records={filtered}
          loading={loading}
          onMonth={(ym) => {
            // load the whole chosen month (up to today for the current month)
            const [yy, mm] = ym.split("-").map(Number);
            const last = new Date(yy, mm, 0);
            const today = new Date();
            const end = last > today ? today : last;
            const pad = (n) => String(n).padStart(2, "0");
            setFilters((f) => ({
              ...f,
              from: `${ym}-01`,
              to: `${end.getFullYear()}-${pad(end.getMonth() + 1)}-${pad(end.getDate())}`,
            }));
          }}
        />
      )}
    </MainLayout>
  );
}
