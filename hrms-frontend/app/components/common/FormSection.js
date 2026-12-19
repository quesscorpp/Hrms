"use client";

// Groups form fields under a small title.
// <FormSection title="Personal details" description="Name and contact"> <InputField .../> ... </FormSection>
// columns: 1, 2 or 3 fields per row on a wide screen.
const COLS = {
  1: "",
  2: "sm:grid-cols-2",
  3: "sm:grid-cols-2 lg:grid-cols-3",
};

export default function FormSection({ title, description, columns = 2, children, className = "" }) {
  return (
    <section className={`rounded-2xl border border-white/10 bg-white/5 p-5 ${className}`}>
      {(title || description) && (
        <header className="mb-4 border-b border-white/10 pb-3">
          {title && <h2 className="text-lg font-semibold text-slate-100">{title}</h2>}
          {description && <p className="mt-0.5 text-sm text-slate-400">{description}</p>}
        </header>
      )}
      <div className={`grid gap-4 ${COLS[columns] || COLS[2]}`}>{children}</div>
    </section>
  );
}
