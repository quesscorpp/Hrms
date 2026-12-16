"use client";

import { useEffect, useSyncExternalStore } from "react";
import { Sun, Moon } from "lucide-react";

// T-08: the theme now FOLLOWS THE SYSTEM (prefers-color-scheme) until the person presses the toggle.
// After they press it, their choice is saved per logged-in user (theme:<email>) and wins over the system.
const getKey = () => {
  try {
    const user = JSON.parse(localStorage.getItem("user") || "{}");
    return user.email ? `theme:${user.email}` : "theme";
  } catch {
    return "theme";
  }
};

const systemTheme = () =>
  typeof window !== "undefined" && window.matchMedia?.("(prefers-color-scheme: light)").matches ? "light" : "dark";

const getThemeSnapshot = () => {
  try {
    return localStorage.getItem(getKey()) || systemTheme();
  } catch {
    return systemTheme();
  }
};

const getServerThemeSnapshot = () => "dark";

const subscribeToTheme = (callback) => {
  const mq = window.matchMedia?.("(prefers-color-scheme: light)");
  window.addEventListener("storage", callback);
  window.addEventListener("theme-change", callback);
  mq?.addEventListener?.("change", callback); // the phone / computer switched dark <-> light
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
  const theme = useSyncExternalStore(subscribeToTheme, getThemeSnapshot, getServerThemeSnapshot);

  useEffect(() => {
    applyTheme(theme);
  }, [theme]);

  const toggle = () => {
    const next = theme === "dark" ? "light" : "dark";
    try {
      localStorage.setItem(getKey(), next);
      localStorage.setItem("theme", next); // also used by the login page
    } catch {
      // the current page can still update even if local storage is unavailable
    }
    applyTheme(next);
    window.dispatchEvent(new Event("theme-change"));
  };

  return (
    <button
      type="button"
      onClick={toggle}
      title={theme === "dark" ? "Switch to light mode" : "Switch to dark mode"}
      aria-label={theme === "dark" ? "Switch to light mode" : "Switch to dark mode"}
      className="flex h-10 w-10 items-center justify-center rounded-full bg-slate-700/40 text-slate-300 transition hover:bg-slate-700/70"
    >
      {theme === "dark" ? <Sun size={18} aria-hidden="true" /> : <Moon size={18} aria-hidden="true" />}
    </button>
  );
}
