"use client";

// T-9.1  React Error Boundary: a crash inside a page shows a friendly message instead of a blank white screen.
// The sidebar and header stay usable because MainLayout wraps only the page content.
import { Component } from "react";
import { AlertTriangle } from "lucide-react";

export function ErrorFallback({ onRetry, error }) {
  return (
    <div role="alert" className="mx-auto my-10 max-w-lg rounded-2xl border border-white/10 bg-[#111833] p-8 text-center shadow-sm">
      <span className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-red-500/10 text-red-400" aria-hidden="true"><AlertTriangle size={26} /></span>
      <h1 className="mt-3 text-xl font-semibold text-slate-100">Something went wrong</h1>
      <p className="mt-2 text-sm text-slate-400">
        This page hit an unexpected problem. Your data is safe. Please try again, or reload the page.
      </p>
      {process.env.NODE_ENV !== "production" && error?.message && (
        <pre className="mt-3 max-h-32 overflow-auto rounded-lg bg-black/30 p-2 text-left text-xs text-red-300">{String(error.message)}</pre>
      )}
      <div className="mt-5 flex flex-wrap justify-center gap-2">
        <button type="button" onClick={onRetry} className="rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white">Try again</button>
        <button type="button" onClick={() => window.location.reload()} className="rounded-full bg-white/10 px-5 py-2 text-sm text-slate-200">Reload page</button>
      </div>
    </div>
  );
}

export default class ErrorBoundary extends Component {
  constructor(props) {
    super(props);
    this.state = { error: null };
  }
  static getDerivedStateFromError(error) {
    return { error };
  }
  componentDidCatch(error, info) {
    console.error("UI crash caught by ErrorBoundary:", error, info?.componentStack);
  }
  componentDidUpdate(prev) {
    // moving to another page clears the error
    if (this.state.error && prev.resetKey !== this.props.resetKey) this.setState({ error: null });
  }
  render() {
    if (this.state.error) return <ErrorFallback error={this.state.error} onRetry={() => this.setState({ error: null })} />;
    return this.props.children;
  }
}
