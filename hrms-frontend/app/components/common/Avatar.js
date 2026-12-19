"use client";

// Round avatar with the first letter(s) of a name, same ring as the top bar.
// <Avatar name="Rekha Jena" size="md" />   size: sm | md | lg
const SIZES = {
  sm: "h-7 w-7 text-[11px]",
  md: "h-9 w-9 text-xs",
  lg: "h-12 w-12 text-base",
};

const initials = (name) => {
  const parts = String(name || "").trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return "?";
  if (parts.length === 1) return parts[0].charAt(0).toUpperCase();
  return (parts[0].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase();
};

export default function Avatar({ name, size = "md", className = "" }) {
  return (
    <span className={`inline-flex shrink-0 rounded-full border-2 border-[#2a8fd0] p-0.5 ${className}`} aria-hidden="true">
      <span className={`flex items-center justify-center rounded-full bg-slate-800 font-semibold text-sky-300 ${SIZES[size] || SIZES.md}`}>
        {initials(name)}
      </span>
    </span>
  );
}
