"use client";

import { useCallback, useEffect, useState } from "react";

interface LinkedTester {
  deviceId: string;
  deviceName: string;
  appVersion: string;
  linkedAt: string;
  lastSeenAt: string;
}

interface ReleaseChannelsConfig {
  publicVersion: string;
  privateVersion: string;
  updatedAt: string;
  linkedTesters: LinkedTester[];
}

interface GitHubReleaseSummary {
  tagName: string;
  name: string;
  body: string;
  prerelease: boolean;
  publishedAt: string;
  htmlUrl: string;
  apkAsset: { name: string; size: number; downloadUrl: string } | null;
}

interface EnvStatus {
  hasAdminPassword: boolean;
  hasTesterCode: boolean;
  hasGithubToken: boolean;
  githubRepo: string;
}

function formatDate(iso: string): string {
  if (!iso) return "—";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString(undefined, {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function formatSizeMb(bytes: number): string {
  if (!bytes) return "—";
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export default function ControlCentrePage() {
  const [loading, setLoading] = useState(true);
  const [authenticated, setAuthenticated] = useState(false);
  const [envStatus, setEnvStatus] = useState<EnvStatus | null>(null);

  const [password, setPassword] = useState("");
  const [loginError, setLoginError] = useState("");
  const [loggingIn, setLoggingIn] = useState(false);

  const [channels, setChannels] = useState<ReleaseChannelsConfig | null>(null);
  const [releases, setReleases] = useState<GitHubReleaseSummary[]>([]);
  const [busyAction, setBusyAction] = useState("");
  const [banner, setBanner] = useState<{ type: "ok" | "err"; text: string } | null>(null);
  const [generatedCode, setGeneratedCode] = useState("");

  const loadState = useCallback(async () => {
    try {
      const res = await fetch("/api/admin/state", { cache: "no-store" });
      if (res.status === 401) {
        setAuthenticated(false);
        return;
      }
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Failed to load state" });
        return;
      }
      setChannels(data.channels);
      setReleases(data.releases || []);
    } catch {
      setBanner({ type: "err", text: "Network error loading Control Centre state." });
    }
  }, []);

  useEffect(() => {
    (async () => {
      try {
        const res = await fetch("/api/auth/status", { cache: "no-store" });
        const data = await res.json();
        setEnvStatus(data.envStatus);
        setAuthenticated(Boolean(data.authenticated));
        if (data.authenticated) {
          await loadState();
        }
      } finally {
        setLoading(false);
      }
    })();
  }, [loadState]);

  async function handleLogin(e: React.FormEvent) {
    e.preventDefault();
    setLoginError("");
    setLoggingIn(true);
    try {
      const res = await fetch("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ password }),
      });
      const data = await res.json();
      if (!res.ok) {
        setLoginError(data.error || "Login failed");
        return;
      }
      setPassword("");
      setAuthenticated(true);
      await loadState();
    } catch {
      setLoginError("Could not reach server.");
    } finally {
      setLoggingIn(false);
    }
  }

  async function handleLogout() {
    await fetch("/api/auth/logout", { method: "POST" });
    setAuthenticated(false);
    setChannels(null);
  }

  async function updateChannel(payload: { publicVersion?: string; privateVersion?: string }, label: string) {
    setBusyAction(label);
    setBanner(null);
    try {
      const res = await fetch("/api/admin/channels", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Update failed" });
        return;
      }
      setChannels(data.channels);
      setBanner({ type: "ok", text: `Updated! ${label}` });
    } catch {
      setBanner({ type: "err", text: "Network error updating release channel." });
    } finally {
      setBusyAction("");
    }
  }

  async function revokeTester(deviceId: string, deviceName: string) {
    if (!window.confirm(`Remove "${deviceName}" from Private Testing? It will revert to the Public channel on its next check.`)) {
      return;
    }
    setBusyAction(`revoke-${deviceId}`);
    setBanner(null);
    try {
      const res = await fetch("/api/admin/testers", {
        method: "DELETE",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ deviceId }),
      });
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Could not revoke device" });
        return;
      }
      setChannels(data.channels);
      setBanner({ type: "ok", text: `Revoked private testing access for "${deviceName}".` });
    } finally {
      setBusyAction("");
    }
  }

  function generateRandomTesterCode() {
    const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789-_";
    const arr = new Uint32Array(44);
    crypto.getRandomValues(arr);
    const code = Array.from(arr, (v) => alphabet[v % alphabet.length]).join("");
    setGeneratedCode(code);
  }

  if (loading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-ivory text-navy font-semibold text-lg">
        Loading EldeRadio Control Centre...
      </div>
    );
  }

  if (!authenticated) {
    return (
      <main className="min-h-screen bg-ivory flex flex-col">
        <header className="bg-navy text-white px-6 py-5 shadow">
          <div className="max-w-3xl mx-auto">
            <h1 className="text-2xl font-bold tracking-tight">EldeRadio Control Centre</h1>
            <p className="text-sm text-sky-100 mt-1">
              Release management for Public &amp; Private Testing phones
            </p>
          </div>
        </header>

        <div className="flex-1 flex items-center justify-center p-6">
          <div className="w-full max-w-md bg-white border-2 border-[#B5ACA0] rounded-2xl shadow-sm p-7">
            <h2 className="text-xl font-bold text-navy mb-2">Admin Sign-In</h2>
            <p className="text-sm text-slate-600 mb-5">
              Enter your <code className="bg-slate-100 px-1.5 py-0.5 rounded">ADMIN_PASSWORD</code> configured in Vercel Environment Variables.
            </p>

            {envStatus && !envStatus.hasAdminPassword && (
              <div className="mb-4 p-3 rounded-xl bg-amber-50 border border-amber-400 text-amber-900 text-sm">
                <strong>Setup needed:</strong> Add <code>ADMIN_PASSWORD</code>, <code>TESTER_ACCESS_CODE</code>, and <code>GITHUB_TOKEN</code> in Vercel → Settings → Environment Variables, then redeploy.
              </div>
            )}

            <form onSubmit={handleLogin} className="space-y-4">
              <div>
                <label className="block text-sm font-semibold text-slate-800 mb-1">
                  Admin Password
                </label>
                <input
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  required
                  className="w-full rounded-xl border-2 border-slate-300 px-4 py-3 text-base text-slate-900 focus:border-navy focus:outline-none"
                  placeholder="Enter admin password"
                />
              </div>

              {loginError && (
                <div className="p-3 rounded-xl bg-red-50 border border-red-300 text-red-800 text-sm font-medium">
                  {loginError}
                </div>
              )}

              <button
                type="submit"
                disabled={loggingIn}
                className="w-full bg-navy hover:bg-[#0d2637] text-white font-bold py-3.5 rounded-xl text-base transition disabled:opacity-60"
              >
                {loggingIn ? "Signing in..." : "Sign In"}
              </button>
            </form>
          </div>
        </div>
      </main>
    );
  }

  const canPromote =
    Boolean(channels?.privateVersion) && channels?.privateVersion !== channels?.publicVersion;

  return (
    <main className="min-h-screen bg-ivory pb-16">
      <header className="bg-navy text-white px-6 py-5 shadow">
        <div className="max-w-5xl mx-auto flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold tracking-tight">EldeRadio Control Centre</h1>
            <p className="text-sm text-sky-100 mt-0.5">
              Repository: <code className="text-amber-200">{envStatus?.githubRepo || "maxb-git/EldeRadio"}</code>
            </p>
          </div>
          <div className="flex items-center gap-3">
            <button
              onClick={() => loadState()}
              className="px-4 py-2 rounded-xl bg-white/15 hover:bg-white/25 text-white text-sm font-semibold transition"
            >
              Refresh
            </button>
            <button
              onClick={handleLogout}
              className="px-4 py-2 rounded-xl bg-white/15 hover:bg-white/25 text-white text-sm font-semibold transition"
            >
              Sign Out
            </button>
          </div>
        </div>
      </header>

      <div className="max-w-5xl mx-auto px-6 mt-6 space-y-6">
        {banner && (
          <div
            className={`p-4 rounded-xl border-2 font-semibold text-sm ${
              banner.type === "ok"
                ? "bg-emerald-50 border-emerald-600 text-emerald-900"
                : "bg-red-50 border-red-600 text-red-900"
            }`}
          >
            {banner.text}
          </div>
        )}

        {envStatus && (!envStatus.hasGithubToken || !envStatus.hasTesterCode) && (
          <div className="p-4 rounded-xl bg-amber-50 border-2 border-amber-500 text-amber-950 text-sm space-y-1">
            <p className="font-bold">Missing Vercel Environment Variables:</p>
            {!envStatus.hasGithubToken && (
              <p>• <code>GITHUB_TOKEN</code> is missing (needed to save channel changes &amp; linked devices).</p>
            )}
            {!envStatus.hasTesterCode && (
              <p>• <code>TESTER_ACCESS_CODE</code> is missing or shorter than 16 characters (needed for Private Tester sign-in on phones).</p>
            )}
          </div>
        )}

        {/* Active Release Channels */}
        <section className="grid grid-cols-1 md:grid-cols-2 gap-5">
          {/* Public Channel */}
          <div className="bg-white border-2 border-navy rounded-2xl p-6 shadow-sm flex flex-col justify-between gap-4">
            <div>
              <div className="flex items-center justify-between">
                <span className="inline-block px-3 py-1 rounded-full text-xs font-bold uppercase tracking-wide bg-emerald-100 text-emerald-900">
                  Public Channel (Default / Elderly Phones)
                </span>
              </div>
              <p className="text-3xl font-extrabold text-navy mt-3">
                {channels?.publicVersion || "Not set"}
              </p>
              <p className="text-sm text-slate-600 mt-1">
                All standard phones automatically stay on this approved version and ignore beta releases.
              </p>
            </div>
            <p className="text-xs text-slate-500">
              Last updated: {formatDate(channels?.updatedAt || "")}
            </p>
          </div>

          {/* Private Testing Channel */}
          <div className="bg-white border-2 border-amberWarm rounded-2xl p-6 shadow-sm flex flex-col justify-between gap-4">
            <div>
              <div className="flex items-center justify-between">
                <span className="inline-block px-3 py-1 rounded-full text-xs font-bold uppercase tracking-wide bg-amber-100 text-amber-950">
                  Private Testing Channel (Linked Testers)
                </span>
              </div>
              <p className="text-3xl font-extrabold text-amberWarm mt-3">
                {channels?.privateVersion || "Not set"}
              </p>
              <p className="text-sm text-slate-600 mt-1">
                Only phones linked with your unguessable Private Tester Code receive this release.
              </p>
            </div>

            {canPromote && (
              <button
                disabled={Boolean(busyAction)}
                onClick={() => {
                  if (
                    window.confirm(
                      `Promote ${channels?.privateVersion} to ALL Public phones (including Grandma's phone)?`
                    )
                  ) {
                    updateChannel(
                      { publicVersion: channels?.privateVersion },
                      `Promoted ${channels?.privateVersion} to Public!`
                    );
                  }
                }}
                className="w-full bg-forest hover:bg-[#0e4e30] text-white font-bold py-3 px-4 rounded-xl text-sm transition disabled:opacity-50"
              >
                Promote {channels?.privateVersion} → Public
              </button>
            )}
          </div>
        </section>

        {/* All GitHub Releases */}
        <section className="bg-white border-2 border-[#B5ACA0] rounded-2xl p-6 shadow-sm">
          <h2 className="text-xl font-bold text-navy mb-1">GitHub Releases</h2>
          <p className="text-sm text-slate-600 mb-4">
            Choose which built release is served to Private Testers and which is live for Public phones.
          </p>

          {releases.length === 0 ? (
            <p className="text-slate-600 text-sm">No GitHub releases found yet.</p>
          ) : (
            <div className="space-y-3">
              {releases.map((rel) => {
                const isPublic = channels?.publicVersion?.toLowerCase() === rel.tagName.toLowerCase();
                const isPrivate = channels?.privateVersion?.toLowerCase() === rel.tagName.toLowerCase();

                return (
                  <div
                    key={rel.tagName}
                    className="border-2 border-slate-200 rounded-xl p-4 flex flex-col md:flex-row md:items-center justify-between gap-4"
                  >
                    <div className="space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <a
                          href={rel.htmlUrl}
                          target="_blank"
                          rel="noreferrer"
                          className="text-lg font-bold text-navy hover:underline"
                        >
                          {rel.tagName}
                        </a>
                        {rel.prerelease && (
                          <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-purple-100 text-purple-900">
                            Pre-release
                          </span>
                        )}
                        {isPublic && (
                          <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-emerald-100 text-emerald-900">
                            LIVE: PUBLIC
                          </span>
                        )}
                        {isPrivate && (
                          <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-amber-100 text-amber-950">
                            LIVE: PRIVATE TEST
                          </span>
                        )}
                      </div>
                      <p className="text-xs text-slate-600">
                        Published {formatDate(rel.publishedAt)} •{" "}
                        {rel.apkAsset
                          ? `${rel.apkAsset.name} (${formatSizeMb(rel.apkAsset.size)})`
                          : "No APK attached yet (still building?)"}
                      </p>
                    </div>

                    <div className="flex flex-wrap items-center gap-2">
                      <button
                        disabled={!rel.apkAsset || isPrivate || Boolean(busyAction)}
                        onClick={() =>
                          updateChannel(
                            { privateVersion: rel.tagName },
                            `Private Testing set to ${rel.tagName}`
                          )
                        }
                        className="px-3.5 py-2 rounded-xl text-sm font-bold border-2 border-amberWarm text-amberWarm hover:bg-amber-50 disabled:opacity-40 transition"
                      >
                        {isPrivate ? "On Private" : "Set Private Test"}
                      </button>

                      <button
                        disabled={!rel.apkAsset || isPublic || Boolean(busyAction)}
                        onClick={() => {
                          if (
                            window.confirm(
                              `Publish ${rel.tagName} to ALL Public phones?`
                            )
                          ) {
                            updateChannel(
                              { publicVersion: rel.tagName },
                              `Public channel set to ${rel.tagName}`
                            );
                          }
                        }}
                        className="px-3.5 py-2 rounded-xl text-sm font-bold bg-navy text-white hover:bg-[#0d2637] disabled:opacity-40 transition"
                      >
                        {isPublic ? "On Public" : "Publish to Public"}
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        {/* Linked Private Tester Phones */}
        <section className="bg-white border-2 border-[#B5ACA0] rounded-2xl p-6 shadow-sm">
          <h2 className="text-xl font-bold text-navy mb-1">
            Linked Private Tester Phones ({channels?.linkedTesters?.length || 0})
          </h2>
          <p className="text-sm text-slate-600 mb-4">
            Phones that signed in via the Admin / Private Tester section at the bottom of Caregiver Settings.
          </p>

          {!channels?.linkedTesters?.length ? (
            <p className="text-sm text-slate-600">
              No phones linked yet. On your test phone, open Caregiver Settings (hold &ldquo;My Books&rdquo; for 5 seconds), scroll to the bottom, enter this Control Centre URL and your <code>TESTER_ACCESS_CODE</code>, and tap <strong>Link as Private Tester</strong>.
            </p>
          ) : (
            <div className="space-y-3">
              {channels.linkedTesters.map((tester) => (
                <div
                  key={tester.deviceId}
                  className="border border-slate-200 rounded-xl p-4 flex flex-wrap items-center justify-between gap-3"
                >
                  <div>
                    <p className="font-bold text-navy">{tester.deviceName}</p>
                    <p className="text-xs text-slate-600">
                      App v{tester.appVersion} • ID: <code>{tester.deviceId.slice(0, 12)}…</code> • Linked{" "}
                      {formatDate(tester.linkedAt)}
                    </p>
                  </div>
                  <button
                    disabled={Boolean(busyAction)}
                    onClick={() => revokeTester(tester.deviceId, tester.deviceName)}
                    className="px-3.5 py-2 rounded-xl text-sm font-bold border-2 border-red-700 text-red-700 hover:bg-red-50 disabled:opacity-40 transition"
                  >
                    Revoke
                  </button>
                </div>
              ))}
            </div>
          )}
        </section>

        {/* Helper: Generate a strong unguessable Private Tester Code */}
        <section className="bg-white border-2 border-[#B5ACA0] rounded-2xl p-6 shadow-sm space-y-3">
          <h2 className="text-lg font-bold text-navy">Generate Unguessable Private Tester Code</h2>
          <p className="text-sm text-slate-600">
            Need a fresh random code for <code>TESTER_ACCESS_CODE</code> in Vercel? Generate one locally in your browser below, paste it into Vercel Environment Variables, and enter the same code in your phone&apos;s Caregiver Settings.
          </p>
          <div className="flex flex-wrap items-center gap-3">
            <button
              onClick={generateRandomTesterCode}
              className="px-4 py-2.5 rounded-xl bg-navy text-white text-sm font-bold hover:bg-[#0d2637] transition"
            >
              Generate 44-Char Random Code
            </button>
            {generatedCode && (
              <code className="px-3 py-2 rounded-xl bg-slate-100 border border-slate-300 text-sm font-mono break-all select-all">
                {generatedCode}
              </code>
            )}
          </div>
        </section>
      </div>
    </main>
  );
}
