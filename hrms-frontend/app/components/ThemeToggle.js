"use client";

import { useEffect, useSyncExternalStore } from "react";
import { Sun, Moon } from "lucide-react";

// The theme is saved per logged-in user (theme:<email>), so each person who
// logs in on the same computer gets the mode they chose. Default is dark.
const getKey = () => {
  try {
    const user = JSON.parse(localStorage.getItem("user") || "{}");
    return user.email ? `theme:${user.email}` : "theme";
  } catch {
    return "theme";
  }
};

const getThemeSnapshot = () => {
  try {
    // T-08: no saved choice yet -> follow the device (system) setting
    return (
      localStorage.getItem(getKey()) ||
      (window.matchMedia?.("(prefers-color-scheme: light)").matches ? "light" : "dark")
    );
  } catch {
    return "dark";
  }
};

const getServerThemeSnapshot = () => "dark";

const subscribeToTheme = (callback) => {
  window.addEventListener("storage", callback);
  window.addEventListener("theme-change", callback);
  const mq = window.matchMedia?.("(prefers-color-scheme: light)");
  mq?.addEventListener?.("change", callback);

  return () => {
    window.removeEventListener("storage", callback);
    window.removeEventListener("theme-change", callback);
    mq?.removeEventListener?.("change", callback);
  };
};

const applyTheme = (theme) => {
  document.documentElement.setAttribute("data-theme", theme);
};

export default function ThemeToggle() {
  const theme = useSyncExternalStore(
    subscribeToTheme,
    getThemeSnapshot,
    getServerThemeSnapshot
  );

  // Apply the saved theme after the component mounts and whenever it changes.
  useEffect(() => {
    applyTheme(theme);
  }, [theme]);

  const toggle = () => {
    const next = theme === "dark" ? "light" : "dark";

    try {
      localStorage.setItem(getKey(), next);
      localStorage.setItem("theme", next); // also used by the login page
    } catch {
      // The current page can still update even if local storage is unavailable.
    }

    applyTheme(next);
    window.dispatchEvent(new Event("theme-change"));
  };

  return (
    <button
      type="button"
      onClick={toggle}
      title={theme === "dark" ? "Switch to light mode" : "Switch to dark mode"}
      aria-label="Toggle dark and light mode"
      className="flex h-10 w-10 items-center justify-center rounded-full bg-slate-700/40 text-slate-300 transition hover:bg-slate-700/70"
    >
      {theme === "dark" ? <Sun size={18} /> : <Moon size={18} />}
    </button>
  );
}
