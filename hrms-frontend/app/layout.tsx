import type { Metadata, Viewport } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "HRMS - Human Resource Management System",
  description: "Enterprise Human Resource Management System",
};

// helps the browser draw native controls / scrollbars for BOTH schemes
export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
  colorScheme: "dark light",
};

// Runs before the page paints (no flash). T-08: with no saved choice it FOLLOWS THE SYSTEM dark / light setting.
const themeScript = `
(function () {
  var root = document.documentElement;
  function system() {
    return window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark";
  }
  function saved() {
    try {
      var email = JSON.parse(localStorage.getItem("user") || "{}").email;
      return localStorage.getItem(email ? "theme:" + email : "theme");
    } catch (e) { return null; }
  }
  root.setAttribute("data-theme", saved() || system());
  try {
    var mq = window.matchMedia("(prefers-color-scheme: light)");
    var onChange = function () { if (!saved()) root.setAttribute("data-theme", system()); };
    if (mq.addEventListener) mq.addEventListener("change", onChange);
  } catch (e) {}
})();
`;

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="en" suppressHydrationWarning>
      <head>
        <script dangerouslySetInnerHTML={{ __html: themeScript }} />
      </head>
      <body>{children}</body>
    </html>
  );
}
