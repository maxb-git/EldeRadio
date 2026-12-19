import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "EldeRadio Control Centre",
  description: "Manage public and private testing releases for EldeRadio Android phones.",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <body className="min-h-screen antialiased">{children}</body>
    </html>
  );
}
