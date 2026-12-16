import Link from "next/link";

export default function NotFound() {
  return (
    <main className="flex min-h-screen flex-col items-center justify-center bg-[#0b1020] p-6 text-center text-slate-200">
      <h1 className="text-2xl font-semibold">Page not found</h1>
      <p className="mt-2 text-sm text-slate-400">The page you are looking for does not exist.</p>
      <Link href="/" className="mt-5 rounded-full bg-sky-500 px-5 py-2 text-sm font-semibold text-white">Go to home</Link>
    </main>
  );
}
