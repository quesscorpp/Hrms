"use client";

// S-01  Auto-refresh of the login token.
//  - the login token lives 24 hours. This component checks it every minute.
//  - when less than 30 minutes are left, it calls POST /api/v1/auth/refresh with the current token
//    and saves the NEW token, so people who are working never get thrown out.
//  - if the refresh fails (token expired / logged out -> 401) the user is sent to the login page.
//  - only if a refresh keeps failing, a yellow warning bar shows the last 2 minutes.
import { useEffect, useRef, useState } from "react";
import { refreshLoginToken } from "@/services/workflowService";

const REFRESH_WHEN_LEFT_SEC = 30 * 60;

const expiryMs = () => {
  try {
    const token = localStorage.getItem("token");
    if (!token) return null;
    const payload = JSON.parse(atob(token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/")));
    return payload.exp ? payload.exp * 1000 : null;
  } catch {
    return null;
  }
};

const logoutNow = () => {
  ["token", "user", "employeeId", "role", "fullName"].forEach((key) =>
    localStorage.removeItem(key)
  );
  sessionStorage.clear();
  window.location.replace(new URL("/login", window.location.origin).href);
};

export default function SessionExpiryWatcher() {
  const [secondsLeft, setSecondsLeft] = useState(null);
  const refreshing = useRef(false);

  useEffect(() => {
    const tick = async () => {
      const end = expiryMs();
      if (!end) return setSecondsLeft(null);
      const left = Math.round((end - Date.now()) / 1000);
      if (left <= 0) return logoutNow();

      if (left <= REFRESH_WHEN_LEFT_SEC && !refreshing.current) {
        refreshing.current = true;
        try {
          const data = await refreshLoginToken();
          if (data?.token) {
            localStorage.setItem("token", data.token);
            setSecondsLeft(null);
            return;
          }
        } catch {
          // a 401 already logged the user out inside request(); other errors: try again next minute
        } finally {
          refreshing.current = false;
        }
      }
      setSecondsLeft(left <= 120 ? left : null);
    };
    queueMicrotask(tick);
    const timer = setInterval(tick, 60000);
    return () => clearInterval(timer);
  }, []);

  if (secondsLeft === null) return null;
  return (
    <div role="alert" className="border-b border-yellow-500/30 bg-yellow-500/10 px-4 py-2 text-center text-sm text-yellow-300">
      Your session will expire in {Math.ceil(secondsLeft / 60)} min and could not be renewed. Save your work, then log in again.
    </div>
  );
}
