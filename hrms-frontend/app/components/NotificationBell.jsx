"use client";

// Bell icon in the header: unread count badge + a panel with the notifications.
// Click a notification -> it is marked as read and opens the related page.
import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { Bell } from "lucide-react";
import { getNotifications, markNotificationRead, markAllNotificationsRead } from "../../services/features/notificationService";

// notification "type" from the backend -> page to open
const ROUTES = { LEAVE: "/leave", PAYSLIP: "/payslips", ATTENDANCE: "/my-attendance" };
const REFRESH_MS = 60 * 1000;

export default function NotificationBell() {
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [items, setItems] = useState([]);
  const [unread, setUnread] = useState(0);
  const [loaded, setLoaded] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const boxRef = useRef(null);

  // loads on mount, whenever the panel opens, after a failed action, and every minute
  useEffect(() => {
    let alive = true;
    const load = async () => {
      const d = await getNotifications();
      if (alive) { setItems(d.items); setUnread(d.unreadCount); setLoaded(true); }
    };
    load();
    const timer = setInterval(load, REFRESH_MS);
    return () => { alive = false; clearInterval(timer); };
  }, [open, reloadKey]);

  // close with Escape or a click outside
  useEffect(() => {
    if (!open) return undefined;
    const onKey = (e) => e.key === "Escape" && setOpen(false);
    const onClick = (e) => { if (boxRef.current && !boxRef.current.contains(e.target)) setOpen(false); };
    document.addEventListener("keydown", onKey);
    document.addEventListener("mousedown", onClick);
    return () => { document.removeEventListener("keydown", onKey); document.removeEventListener("mousedown", onClick); };
  }, [open]);

  const openItem = async (n) => {
    setOpen(false);
    if (!n.read) {
      setItems((list) => list.map((x) => (x.id === n.id ? { ...x, read: true } : x)));
      setUnread((u) => Math.max(0, u - 1));
      try { await markNotificationRead(n.id); } catch { setReloadKey((k) => k + 1); } // undo by reloading the real state
    }
    if (ROUTES[n.type]) router.push(ROUTES[n.type]);
  };

  const readAll = async () => {
    setItems((list) => list.map((x) => ({ ...x, read: true })));
    setUnread(0);
    try { await markAllNotificationsRead(); } catch { setReloadKey((k) => k + 1); }
  };

  return (
    <div ref={boxRef} className="relative">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-label={unread ? `Notifications, ${unread} unread` : "Notifications"}
        aria-haspopup="true"
        aria-expanded={open}
        className="relative flex h-9 w-9 items-center justify-center rounded-full bg-slate-700/40 text-slate-200 transition hover:bg-sky-500/20 hover:text-sky-300"
      >
        <Bell size={18} aria-hidden="true" />
        {unread > 0 && (
          <span className="absolute -right-1 -top-1 flex h-4 min-w-4 items-center justify-center rounded-full bg-red-500 px-1 text-[10px] font-bold text-white">
            {unread > 9 ? "9+" : unread}
          </span>
        )}
      </button>

      {open && (
        <div role="region" aria-label="Notifications"
          className="absolute right-0 top-full z-50 mt-2 max-h-96 w-[min(92vw,340px)] overflow-y-auto rounded-xl border border-white/10 bg-[#0b1020] p-2 shadow-xl">
          <div className="flex items-center justify-between px-2 py-1">
            <p className="text-sm font-semibold text-slate-100">Notifications</p>
            {unread > 0 && (
              <button type="button" onClick={readAll} className="text-xs font-medium text-sky-400 hover:text-sky-300">Mark all as read</button>
            )}
          </div>
          {!loaded && <p className="px-2 py-3 text-sm text-slate-400">Loading...</p>}
          {loaded && items.length === 0 && <p className="px-2 py-3 text-sm text-slate-400">No notifications yet.</p>}
          <ul>
            {items.map((n, i) => (
              <li key={n.id ?? i}>
                <button type="button" onClick={() => openItem(n)}
                  className="flex w-full items-start gap-2 rounded-lg px-2 py-2 text-left hover:bg-white/5">
                  <span aria-hidden="true" className={`mt-1.5 h-2 w-2 shrink-0 rounded-full ${n.read ? "bg-transparent" : "bg-sky-400"}`} />
                  <span className="min-w-0">
                    <span className={`block text-sm ${n.read ? "text-slate-300" : "font-semibold text-slate-100"}`}>{n.title || n.message}</span>
                    {n.title && n.message && <span className="block text-xs text-slate-400">{n.message}</span>}
                    {n.createdAt && <span className="mt-0.5 block text-[11px] text-slate-500">{new Date(n.createdAt).toLocaleString()}</span>}
                    {!n.read && <span className="sr-only">Unread</span>}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
