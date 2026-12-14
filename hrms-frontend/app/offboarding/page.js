"use client";

// S-5.2  Offboarding Kanban (HR Admin / Super Admin)
//  - drag a card to another column -> PATCH /offboarding/{id} { status }
//  - the card moves at once; if the backend says no (409 + blockers) it jumps back and shows why
//  - blockers (e.g. "MacBook Pro not returned") show in red on the card
//  - the board reloads every 10 seconds so changes by others show up (real time)
import { useCallback, useEffect, useRef, useState } from "react";
import MainLayout from "../components/MainLayout";
import Alert from "../components/common/Alert";
import { OFFBOARDING_LANES, getOffboarding, moveOffboarding } from "@/services/workflowService";
import { useSession } from "@/services/features/utils/useSession";

const ROLES = ["HR_ADMIN", "SUPER_ADMIN"];

export default function OffboardingPage() {
  const { role, ready } = useSession();
  const [cards, setCards] = useState([]);
  const [error, setError] = useState("");
  const [overLane, setOverLane] = useState("");
  const dragging = useRef(false);

  const load = useCallback(async () => {
    if (dragging.current) return; // do not reload while a card is being dragged
    try {
      setCards(await getOffboarding());
    } catch (e) {
      setError(e.message);
    }
  }, []);

  useEffect(() => {
    queueMicrotask(load);
    const timer = setInterval(load, 10000);
    return () => clearInterval(timer);
  }, [load]);

  const move = async (id, status) => {
    const card = cards.find((c) => c.id === id);
    if (!card || card.status === status) return;
    const before = cards;
    setCards((list) => list.map((c) => (c.id === id ? { ...c, status } : c))); // instant
    setError("");
    try {
      await moveOffboarding(id, status);
      await load();
    } catch (e) {
      setCards(before); // roll back
      setError(e.message);
    }
  };

  if (ready && !ROLES.includes(role)) {
    return (
      <MainLayout>
        <Alert type="warning" message="Only HR Admin and Super Admin can open the offboarding tracker." />
      </MainLayout>
    );
  }

  return (
    <MainLayout>
      <h1 className="text-2xl font-semibold text-slate-100">Offboarding tracker</h1>
      <p className="mb-5 mt-1 text-sm text-slate-400">
        Drag a card to the next clearance step. A card cannot be completed while blockers remain.
      </p>
      {error && <Alert type="error" message={error} onClose={() => setError("")} className="mb-4" />}

      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
        {OFFBOARDING_LANES.map((lane) => {
          const list = cards.filter((c) => c.status === lane.key);
          return (
            <section
              key={lane.key}
              aria-label={lane.label}
              onDragOver={(e) => {
                e.preventDefault();
                setOverLane(lane.key);
              }}
              onDragLeave={() => setOverLane("")}
              onDrop={(e) => {
                e.preventDefault();
                setOverLane("");
                dragging.current = false;
                move(Number(e.dataTransfer.getData("text/plain")), lane.key);
              }}
              className={`min-h-64 rounded-2xl border p-3 ${
                overLane === lane.key ? "border-sky-400 bg-sky-500/10" : "border-white/10 bg-white/[.03]"
              }`}
            >
              <h2 className="mb-3 text-sm font-semibold text-slate-200">
                {lane.label} <span className="text-xs text-slate-500">({list.length})</span>
              </h2>
              <div className="space-y-3">
                {list.map((c) => (
                  <article
                    key={c.id}
                    draggable
                    onDragStart={(e) => {
                      dragging.current = true;
                      e.dataTransfer.setData("text/plain", String(c.id));
                    }}
                    onDragEnd={() => {
                      dragging.current = false;
                    }}
                    className="cursor-grab rounded-xl border border-white/10 bg-slate-900 p-3"
                  >
                    <p className="font-medium text-slate-100">{c.employeeName || `Employee #${c.employeeId}`}</p>
                    <p className="mt-1 text-xs text-slate-400">Last day: {c.exitDate || "-"}</p>
                    {(c.blockers || []).map((b, i) => (
                      <p key={i} className="mt-2 rounded-lg bg-red-500/10 px-2 py-1 text-xs text-red-300">
                        Blocker: {typeof b === "string" ? b : b.description || b.message}
                      </p>
                    ))}
                    {/* keyboard / phone users cannot drag, so they get a menu too */}
                    <select
                      aria-label={`Move ${c.employeeName || c.id} to`}
                      value={c.status}
                      onChange={(e) => move(c.id, e.target.value)}
                      className="mt-3 w-full rounded-lg border border-white/10 bg-slate-950 px-2 py-1.5 text-xs text-slate-200"
                    >
                      {OFFBOARDING_LANES.map((l) => (
                        <option key={l.key} value={l.key}>{l.label}</option>
                      ))}
                    </select>
                  </article>
                ))}
                {list.length === 0 && <p className="py-6 text-center text-xs text-slate-500">Nothing here</p>}
              </div>
            </section>
          );
        })}
      </div>
    </MainLayout>
  );
}
