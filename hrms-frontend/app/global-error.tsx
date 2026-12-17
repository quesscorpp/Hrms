"use client";

// Last line of defence: even a crash in the root layout shows a friendly page (T-9.1).
export default function GlobalError({ reset }: { error: Error; reset: () => void }) {
  return (
    <html lang="en">
      <body style={{ margin: 0, background: "#0b1020", color: "#e2e8f0", fontFamily: "Arial, sans-serif" }}>
        <main role="alert" style={{ maxWidth: 480, margin: "15vh auto", padding: 24, textAlign: "center" }}>
          <h1 style={{ fontSize: 22 }}>Something went wrong</h1>
          <p style={{ color: "#94a3b8", fontSize: 14 }}>An unexpected error happened. Please try again or reload the page.</p>
          <button onClick={reset} style={{ marginRight: 8, padding: "8px 20px", borderRadius: 999, border: 0, background: "#0369a1", color: "#fff", fontWeight: 600 }}>Try again</button>
          <button onClick={() => window.location.reload()} style={{ padding: "8px 20px", borderRadius: 999, border: 0, background: "#334155", color: "#fff" }}>Reload</button>
        </main>
      </body>
    </html>
  );
}
