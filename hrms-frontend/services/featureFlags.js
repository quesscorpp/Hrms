"use client";

// S-9.1  Live feature flags for the logged-in user's organization.
// - loads GET /feature-flags/me
// - re-loads every 15 seconds AND immediately when the Super Admin page toggles a flag
//   (event "hrms-feature-flags-updated"), so a module disappears without a page refresh.
import { useEffect, useState } from "react";
import { getMyFlags } from "./workflowService";

export const FLAGS_EVENT = "hrms-feature-flags-updated";

// menu link -> words that appear in its flag key (e.g. EXPENSES_MODULE). Only hides a link when
// a flag with that word exists AND is OFF. Unknown flags never hide anything.
export const MODULE_WORDS = {
  "/expenses/admin": ["EXPENSE"],
  "/my-expenses": ["EXPENSE"],
  "/my-assets": ["ASSET"],
  "/my-offboarding": ["OFFBOARD"],
  "/offboarding": ["OFFBOARD"],
  "/reports": ["REPORT"],
  "/manager/approvals": ["APPROVAL"],
  "/recruitment": ["RECRUIT"],
};

export const isModuleOff = (flags, href) => {
  const words = MODULE_WORDS[href];
  if (!words) return false;
  return Object.entries(flags).some(
    ([key, on]) => on === false && words.some((w) => key.toUpperCase().includes(w))
  );
};

export function useMyFeatureFlags() {
  const [flags, setFlags] = useState({});

  useEffect(() => {
    let alive = true;
    const load = () =>
      getMyFlags()
        .then((f) => alive && setFlags(f))
        .catch(() => {}); // flags are optional: never break the page
    queueMicrotask(load);
    const timer = setInterval(load, 15000);
    window.addEventListener(FLAGS_EVENT, load);
    return () => {
      alive = false;
      clearInterval(timer);
      window.removeEventListener(FLAGS_EVENT, load);
    };
  }, []);

  return flags;
}
