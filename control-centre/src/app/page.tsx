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

interface RemotePodcastFeed {
  id: string;
  feedUrl: string;
  customTitle: string;
  maxEpisodes: number;
}

interface ListenerHeartbeat {
  deviceName: string;
  appVersion: string;
  bookCount: number;
  lastSyncSummary: string;
  seenAt: string;
}

interface ListenerProfile {
  profileId: string;
  displayName: string;
  syncCode: string;
  configVersion: number;
  updatedAt: string;
  driveFolderId: string;
  driveApiKey: string;
  wifiOnlySync: boolean;
  deleteRemovedBooks: boolean;
  dailySyncHour: number;
  dailySyncMinute: number;
  sleepTimerEnabled: boolean;
  sleepWindowStartMinutes: number;
  sleepWindowEndMinutes: number;
  sleepDurationMinutes: number;
  releaseChannel: "public" | "private";
  podcastFeeds: RemotePodcastFeed[];
  lastHeartbeat: ListenerHeartbeat | null;
}

interface EnvStatus {
  hasAdminPassword: boolean;
  hasCaregiverPasswords: boolean;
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

function minutesToHHMM(minutes: number): string {
  const safe = ((minutes % 1440) + 1440) % 1440;
  const h = Math.floor(safe / 60);
  const m = safe % 60;
  return `${String(h).padStart(2, "0")}:${String(m).padStart(2, "0")}`;
}

function hhmmToMinutes(val: string, fallback: number): number {
  const [hStr, mStr] = val.split(":");
  const h = Number(hStr);
  const m = Number(mStr);
  if (!Number.isFinite(h) || !Number.isFinite(m)) return fallback;
  return Math.max(0, Math.min(23, h)) * 60 + Math.max(0, Math.min(59, m));
}

export default function ControlCentrePage() {
  const [loading, setLoading] = useState(true);
  const [authenticated, setAuthenticated] = useState(false);
  const [role, setRole] = useState<"admin" | "caregiver" | null>(null);
  const [envStatus, setEnvStatus] = useState<EnvStatus | null>(null);
  const [activeTab, setActiveTab] = useState<"caregiver" | "releases">("caregiver");

  const [password, setPassword] = useState("");
  const [loginError, setLoginError] = useState("");
  const [loggingIn, setLoggingIn] = useState(false);

  // Admin Release Channels state
  const [channels, setChannels] = useState<ReleaseChannelsConfig | null>(null);
  const [releases, setReleases] = useState<GitHubReleaseSummary[]>([]);

  // Multi-Caregiver Listener Profiles state
  const [profiles, setProfiles] = useState<ListenerProfile[]>([]);
  const [selectedProfileId, setSelectedProfileId] = useState<string>("");
  const [draft, setDraft] = useState<ListenerProfile | null>(null);
  const [newProfileName, setNewProfileName] = useState("");
  const [newPodcastUrl, setNewPodcastUrl] = useState("");
  const [newPodcastTitle, setNewPodcastTitle] = useState("");
  const [newPodcastMaxEpisodes, setNewPodcastMaxEpisodes] = useState(5);

  const [busyAction, setBusyAction] = useState("");
  const [banner, setBanner] = useState<{ type: "ok" | "err"; text: string } | null>(null);
  const [generatedCode, setGeneratedCode] = useState("");

  const selectProfile = useCallback((list: ListenerProfile[], preferredId?: string) => {
    const target =
      list.find((p) => p.profileId === preferredId) ||
      list.find((p) => p.profileId === selectedProfileId) ||
      list[0] ||
      null;
    setSelectedProfileId(target?.profileId || "");
    setDraft(target ? { ...target, podcastFeeds: [...target.podcastFeeds] } : null);
  }, [selectedProfileId]);

  const loadProfiles = useCallback(async (preferredId?: string) => {
    const res = await fetch("/api/caregiver/profiles", { cache: "no-store" });
    if (res.status === 401) {
      setAuthenticated(false);
      return;
    }
    const data = await res.json();
    if (!res.ok) {
      setBanner({ type: "err", text: data.error || "Failed to load caregiver profiles." });
      return;
    }
    const list: ListenerProfile[] = data.profiles || [];
    setProfiles(list);
    selectProfile(list, preferredId);
  }, [selectProfile]);

  const loadAdminState = useCallback(async () => {
    const res = await fetch("/api/admin/state", { cache: "no-store" });
    if (!res.ok) return;
    const data = await res.json();
    setChannels(data.channels);
    setReleases(data.releases || []);
  }, []);

  const refreshAll = useCallback(async (userRole: "admin" | "caregiver" | null) => {
    await loadProfiles();
    if (userRole === "admin") {
      await loadAdminState();
    }
  }, [loadProfiles, loadAdminState]);

  useEffect(() => {
    (async () => {
      try {
        const res = await fetch("/api/auth/status", { cache: "no-store" });
        const data = await res.json();
        setEnvStatus(data.envStatus);
        setAuthenticated(Boolean(data.authenticated));
        setRole(data.role || null);
        if (data.authenticated) {
          await refreshAll(data.role || null);
        }
      } finally {
        setLoading(false);
      }
    })();
  }, [refreshAll]);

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
      setRole(data.role);
      setActiveTab("caregiver");
      await refreshAll(data.role);
    } catch {
      setLoginError("Could not reach server.");
    } finally {
      setLoggingIn(false);
    }
  }

  async function handleLogout() {
    await fetch("/api/auth/logout", { method: "POST" });
    setAuthenticated(false);
    setRole(null);
    setChannels(null);
    setProfiles([]);
    setDraft(null);
  }

  async function createListenerProfile(e: React.FormEvent) {
    e.preventDefault();
    if (!newProfileName.trim()) return;
    setBusyAction("create-profile");
    setBanner(null);
    try {
      const res = await fetch("/api/caregiver/profiles", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "create", displayName: newProfileName.trim() }),
      });
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Could not create profile." });
        return;
      }
      setNewProfileName("");
      const list: ListenerProfile[] = data.profiles || [];
      setProfiles(list);
      selectProfile(list, data.profile?.profileId);
      setBanner({
        type: "ok",
        text: `Created "${data.profile?.displayName}"! Pair her phone once using the Profile ID & Sync Key below.`,
      });
    } finally {
      setBusyAction("");
    }
  }

  async function saveDraftProfile(nextDraft: ListenerProfile, successMsg = "Saved! Her phone will apply these changes automatically on its next sync.") {
    setBusyAction("save-profile");
    setBanner(null);
    try {
      const res = await fetch("/api/caregiver/profiles", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "update", ...nextDraft }),
      });
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Failed to save changes." });
        return;
      }
      const list: ListenerProfile[] = data.profiles || [];
      setProfiles(list);
      selectProfile(list, data.profile?.profileId);
      setBanner({ type: "ok", text: successMsg });
    } finally {
      setBusyAction("");
    }
  }

  async function addPodcastToDraft() {
    if (!draft || !newPodcastUrl.trim()) return;
    const url = newPodcastUrl.trim();
    const updated: ListenerProfile = {
      ...draft,
      podcastFeeds: [
        ...draft.podcastFeeds,
        {
          id: "",
          feedUrl: url,
          customTitle: newPodcastTitle.trim(),
          maxEpisodes: newPodcastMaxEpisodes,
        },
      ],
    };
    setNewPodcastUrl("");
    setNewPodcastTitle("");
    await saveDraftProfile(
      updated,
      `Podcast added for ${draft.displayName}! Her phone will download the latest episodes automatically.`
    );
  }

  async function removePodcastFromDraft(feedId: string) {
    if (!draft) return;
    const updated: ListenerProfile = {
      ...draft,
      podcastFeeds: draft.podcastFeeds.filter((f) => f.id !== feedId),
    };
    await saveDraftProfile(updated, "Podcast removed from her phone's sync list.");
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
    } finally {
      setBusyAction("");
    }
  }

  async function revokeTester(deviceId: string, deviceName: string) {
    if (!window.confirm(`Remove "${deviceName}" from Private Testing?`)) return;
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
    setGeneratedCode(Array.from(arr, (v) => alphabet[v % alphabet.length]).join(""));
  }

  if (loading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-ivory text-navy font-semibold text-lg">
        Loading EldeRadio Caregiver Portal...
      </div>
    );
  }

  if (!authenticated) {
    return (
      <main className="min-h-screen bg-ivory flex flex-col">
        <header className="bg-navy text-white px-6 py-5 shadow">
          <div className="max-w-3xl mx-auto">
            <h1 className="text-2xl font-bold tracking-tight">EldeRadio Caregiver Portal</h1>
            <p className="text-sm text-sky-100 mt-1">
              Remotely manage audiobooks, podcasts, sleep timers, and app releases
            </p>
          </div>
        </header>

        <div className="flex-1 flex items-center justify-center p-6">
          <div className="w-full max-w-md bg-white border-2 border-[#B5ACA0] rounded-2xl shadow-sm p-7">
            <h2 className="text-xl font-bold text-navy mb-2">Caregiver / Admin Sign-In</h2>
            <p className="text-sm text-slate-600 mb-5">
              Sign in with your Admin password or a family Caregiver password configured in Vercel.
            </p>

            {envStatus && !envStatus.hasAdminPassword && (
              <div className="mb-4 p-3 rounded-xl bg-amber-50 border border-amber-400 text-amber-900 text-sm">
                <strong>Setup needed:</strong> Add <code>ADMIN_PASSWORD</code>, <code>TESTER_ACCESS_CODE</code>, and <code>GITHUB_TOKEN</code> in Vercel → Environment Variables.
              </div>
            )}

            <form onSubmit={handleLogin} className="space-y-4">
              <div>
                <label className="block text-sm font-semibold text-slate-800 mb-1">Password</label>
                <input
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  required
                  className="w-full rounded-xl border-2 border-slate-300 px-4 py-3 text-base text-slate-900 focus:border-navy focus:outline-none"
                  placeholder="Enter password"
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
            <h1 className="text-2xl font-bold tracking-tight">EldeRadio Caregiver Portal</h1>
            <p className="text-sm text-sky-100 mt-0.5">
              Signed in as{" "}
              <span className="font-bold text-amber-200 uppercase">{role}</span>
              {" • "}
              <code className="text-sky-200">{envStatus?.githubRepo || "maxb-git/EldeRadio"}</code>
            </p>
          </div>
          <div className="flex items-center gap-3">
            <button
              onClick={() => refreshAll(role)}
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

        {/* Navigation Tabs */}
        <div className="max-w-5xl mx-auto mt-4 flex gap-2">
          <button
            onClick={() => setActiveTab("caregiver")}
            className={`px-5 py-2.5 rounded-xl text-sm font-bold transition ${
              activeTab === "caregiver"
                ? "bg-white text-navy shadow"
                : "bg-white/10 text-white hover:bg-white/20"
            }`}
          >
            Listener Phones &amp; Remote Settings ({profiles.length})
          </button>
          {role === "admin" && (
            <button
              onClick={() => setActiveTab("releases")}
              className={`px-5 py-2.5 rounded-xl text-sm font-bold transition ${
                activeTab === "releases"
                  ? "bg-white text-navy shadow"
                  : "bg-white/10 text-white hover:bg-white/20"
              }`}
            >
              App Releases &amp; Private Testing
            </button>
          )}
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

        {/* ==================== TAB 1: CAREGIVER PORTAL ==================== */}
        {activeTab === "caregiver" && (
          <div className="space-y-6">
            {/* Listener selector + create new */}
            <section className="bg-white border-2 border-[#B5ACA0] rounded-2xl p-6 shadow-sm space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-4">
                <div>
                  <h2 className="text-xl font-bold text-navy">Listener Phones</h2>
                  <p className="text-sm text-slate-600">
                    All settings &amp; API keys are stored encrypted (AES-256-GCM). Changes apply silently on her phone at 2:00 AM or next app open.
                  </p>
                </div>
              </div>

              {profiles.length > 0 && (
                <div className="flex flex-wrap gap-2">
                  {profiles.map((p) => (
                    <button
                      key={p.profileId}
                      onClick={() => selectProfile(profiles, p.profileId)}
                      className={`px-4 py-2.5 rounded-xl text-sm font-bold border-2 transition ${
                        p.profileId === selectedProfileId
                          ? "bg-navy text-white border-navy"
                          : "bg-ivory text-navy border-[#B5ACA0] hover:border-navy"
                      }`}
                    >
                      {p.displayName}
                    </button>
                  ))}
                </div>
              )}

              <form onSubmit={createListenerProfile} className="flex flex-wrap gap-3 pt-2 border-t border-slate-200">
                <input
                  type="text"
                  value={newProfileName}
                  onChange={(e) => setNewProfileName(e.target.value)}
                  placeholder="Add a listener phone (e.g. Grandma's Phone)"
                  className="flex-1 min-w-[220px] rounded-xl border-2 border-slate-300 px-4 py-2.5 text-sm text-slate-900 focus:border-navy focus:outline-none"
                />
                <button
                  type="submit"
                  disabled={!newProfileName.trim() || Boolean(busyAction)}
                  className="px-5 py-2.5 rounded-xl bg-forest hover:bg-[#0e4e30] text-white text-sm font-bold disabled:opacity-50 transition"
                >
                  + Create Listener Profile
                </button>
              </form>
            </section>

            {/* Selected Listener Profile Editor */}
            {draft && (
              <div className="space-y-6">
                {/* Live Status & One-Time Pairing Info */}
                <section className="grid grid-cols-1 md:grid-cols-2 gap-5">
                  <div className="bg-white border-2 border-navy rounded-2xl p-5 space-y-2">
                    <span className="inline-block px-3 py-1 rounded-full text-xs font-bold uppercase bg-sky-100 text-navy">
                      Phone Live Status
                    </span>
                    <h3 className="text-xl font-extrabold text-navy">{draft.displayName}</h3>
                    {draft.lastHeartbeat ? (
                      <div className="text-sm text-slate-700 space-y-1">
                        <p>
                          <strong>Device:</strong> {draft.lastHeartbeat.deviceName} (v{draft.lastHeartbeat.appVersion})
                        </p>
                        <p>
                          <strong>Last synced:</strong> {formatDate(draft.lastHeartbeat.seenAt)}
                        </p>
                        <p>
                          <strong>Library:</strong> {draft.lastHeartbeat.bookCount} book(s)/podcast(s) —{" "}
                          {draft.lastHeartbeat.lastSyncSummary || "Up to date"}
                        </p>
                      </div>
                    ) : (
                      <p className="text-sm text-slate-600">
                        Not paired yet. Enter the Profile ID and Sync Key on the right once in her phone&apos;s Caregiver Settings.
                      </p>
                    )}
                  </div>

                  <div className="bg-white border-2 border-amberWarm rounded-2xl p-5 space-y-2">
                    <span className="inline-block px-3 py-1 rounded-full text-xs font-bold uppercase bg-amber-100 text-amber-950">
                      One-Time Phone Pairing Info
                    </span>
                    <p className="text-xs text-slate-600">
                      Enter these once in Caregiver Settings → <strong>Remote Caregiver Link</strong> on her phone:
                    </p>
                    <div className="text-sm space-y-1.5">
                      <p>
                        <strong>Portal URL:</strong>{" "}
                        <code className="bg-slate-100 px-2 py-0.5 rounded select-all">
                          {typeof window !== "undefined" ? window.location.origin : ""}
                        </code>
                      </p>
                      <p>
                        <strong>Profile ID:</strong>{" "}
                        <code className="bg-slate-100 px-2 py-0.5 rounded select-all font-bold">
                          {draft.profileId}
                        </code>
                      </p>
                      <p>
                        <strong>Sync Key:</strong>{" "}
                        <code className="bg-slate-100 px-2 py-0.5 rounded select-all break-all text-xs">
                          {draft.syncCode}
                        </code>
                      </p>
                    </div>
                  </div>
                </section>

                {/* Remote Podcasts Manager */}
                <section className="bg-white border-2 border-[#B5ACA0] rounded-2xl p-6 shadow-sm space-y-4">
                  <h3 className="text-lg font-bold text-navy">
                    Remote Podcast Feeds ({draft.podcastFeeds.length})
                  </h3>
                  <p className="text-sm text-slate-600">
                    Add or remove podcasts remotely — her phone downloads new episodes automatically at{" "}
                    {minutesToHHMM(draft.dailySyncHour * 60 + draft.dailySyncMinute)} each night.
                  </p>

                  <div className="flex flex-wrap gap-2">
                    <button
                      type="button"
                      onClick={() => {
                        setNewPodcastUrl("https://feeds.bbcsoundsrss.media/ShippingForecast.rss");
                        setNewPodcastTitle("The Shipping Forecast");
                      }}
                      className="px-3.5 py-2 rounded-xl text-xs font-bold border-2 border-navy text-navy hover:bg-sky-50"
                    >
                      + Preset: BBC Shipping Forecast
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setNewPodcastUrl("https://podcasts.files.bbci.co.uk/p0cjyk2w.rss");
                        setNewPodcastTitle("The Sleeping Forecast");
                      }}
                      className="px-3.5 py-2 rounded-xl text-xs font-bold border-2 border-navy text-navy hover:bg-sky-50"
                    >
                      + Preset: BBC Sleeping Forecast
                    </button>
                  </div>

                  <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                    <input
                      type="url"
                      value={newPodcastUrl}
                      onChange={(e) => setNewPodcastUrl(e.target.value)}
                      placeholder="Podcast RSS URL (https://...)"
                      className="md:col-span-2 rounded-xl border-2 border-slate-300 px-3.5 py-2.5 text-sm"
                    />
                    <input
                      type="text"
                      value={newPodcastTitle}
                      onChange={(e) => setNewPodcastTitle(e.target.value)}
                      placeholder="Display Name (optional)"
                      className="rounded-xl border-2 border-slate-300 px-3.5 py-2.5 text-sm"
                    />
                  </div>

                  <div className="flex flex-wrap items-center gap-3">
                    <label className="text-sm font-semibold text-slate-700">Keep latest:</label>
                    {[3, 5, 10].map((n) => (
                      <button
                        key={n}
                        type="button"
                        onClick={() => setNewPodcastMaxEpisodes(n)}
                        className={`px-3 py-1.5 rounded-lg text-xs font-bold border ${
                          newPodcastMaxEpisodes === n
                            ? "bg-navy text-white border-navy"
                            : "bg-white text-slate-800 border-slate-300"
                        }`}
                      >
                        {n} episodes
                      </button>
                    ))}
                    <button
                      type="button"
                      disabled={!newPodcastUrl.trim() || Boolean(busyAction)}
                      onClick={addPodcastToDraft}
                      className="ml-auto px-5 py-2.5 rounded-xl bg-forest hover:bg-[#0e4e30] text-white text-sm font-bold disabled:opacity-40"
                    >
                      Add Podcast to Her Phone
                    </button>
                  </div>

                  {draft.podcastFeeds.length > 0 && (
                    <div className="space-y-2 pt-2">
                      {draft.podcastFeeds.map((f) => (
                        <div
                          key={f.id || f.feedUrl}
                          className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-xl bg-ivory border border-[#B5ACA0]"
                        >
                          <div>
                            <p className="font-bold text-navy text-sm">
                              {f.customTitle || f.feedUrl}
                            </p>
                            <p className="text-xs text-slate-600">
                              Latest {f.maxEpisodes} episodes • {f.feedUrl}
                            </p>
                          </div>
                          <button
                            type="button"
                            disabled={Boolean(busyAction)}
                            onClick={() => removePodcastFromDraft(f.id)}
                            className="px-3 py-1.5 rounded-lg text-xs font-bold border border-red-700 text-red-700 hover:bg-red-50"
                          >
                            Remove
                          </button>
                        </div>
                      ))}
                    </div>
                  )}
                </section>

                {/* Remote Drive, Sleep Timer & 2 AM Nightly Sync Settings */}
                <section className="bg-white border-2 border-[#B5ACA0] rounded-2xl p-6 shadow-sm space-y-5">
                  <h3 className="text-lg font-bold text-navy">
                    Google Drive, Night Sleep Timer &amp; 2:00 AM Auto-Sync
                  </h3>

                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    <div>
                      <label className="block text-sm font-semibold text-slate-800 mb-1">
                        Google Drive Folder URL or ID
                      </label>
                      <input
                        type="text"
                        value={draft.driveFolderId}
                        onChange={(e) => setDraft({ ...draft, driveFolderId: e.target.value })}
                        placeholder="Paste Drive folder URL or ID"
                        className="w-full rounded-xl border-2 border-slate-300 px-3.5 py-2.5 text-sm"
                      />
                    </div>
                    <div>
                      <label className="block text-sm font-semibold text-slate-800 mb-1">
                        Google Drive API Key
                      </label>
                      <input
                        type="password"
                        value={draft.driveApiKey}
                        onChange={(e) => setDraft({ ...draft, driveApiKey: e.target.value })}
                        placeholder="AIza..."
                        className="w-full rounded-xl border-2 border-slate-300 px-3.5 py-2.5 text-sm"
                      />
                    </div>
                  </div>

                  <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-2 border-t border-slate-200">
                    <div>
                      <label className="block text-sm font-semibold text-slate-800 mb-1">
                        Daily Auto-Sync Time
                      </label>
                      <input
                        type="time"
                        value={minutesToHHMM(draft.dailySyncHour * 60 + draft.dailySyncMinute)}
                        onChange={(e) => {
                          const total = hhmmToMinutes(e.target.value, 120);
                          setDraft({
                            ...draft,
                            dailySyncHour: Math.floor(total / 60),
                            dailySyncMinute: total % 60,
                          });
                        }}
                        className="w-full rounded-xl border-2 border-slate-300 px-3.5 py-2.5 text-sm"
                      />
                    </div>

                    <div>
                      <label className="block text-sm font-semibold text-slate-800 mb-1">
                        Night Sleep Window Start
                      </label>
                      <input
                        type="time"
                        value={minutesToHHMM(draft.sleepWindowStartMinutes)}
                        onChange={(e) =>
                          setDraft({
                            ...draft,
                            sleepWindowStartMinutes: hhmmToMinutes(e.target.value, 20 * 60),
                          })
                        }
                        className="w-full rounded-xl border-2 border-slate-300 px-3.5 py-2.5 text-sm"
                      />
                    </div>

                    <div>
                      <label className="block text-sm font-semibold text-slate-800 mb-1">
                        Night Sleep Window End
                      </label>
                      <input
                        type="time"
                        value={minutesToHHMM(draft.sleepWindowEndMinutes)}
                        onChange={(e) =>
                          setDraft({
                            ...draft,
                            sleepWindowEndMinutes: hhmmToMinutes(e.target.value, 6 * 60),
                          })
                        }
                        className="w-full rounded-xl border-2 border-slate-300 px-3.5 py-2.5 text-sm"
                      />
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-6 pt-2">
                    <label className="flex items-center gap-2 text-sm font-semibold text-slate-800">
                      <input
                        type="checkbox"
                        checked={draft.sleepTimerEnabled}
                        onChange={(e) => setDraft({ ...draft, sleepTimerEnabled: e.target.checked })}
                        className="h-4 w-4"
                      />
                      Auto Night Sleep Timer
                    </label>

                    <div className="flex items-center gap-2">
                      <label className="text-sm font-semibold text-slate-800">Stop after:</label>
                      <select
                        value={draft.sleepDurationMinutes}
                        onChange={(e) =>
                          setDraft({ ...draft, sleepDurationMinutes: Number(e.target.value) })
                        }
                        className="rounded-lg border-2 border-slate-300 px-3 py-1.5 text-sm font-semibold"
                      >
                        {[5, 10, 15, 20, 30, 45, 60].map((m) => (
                          <option key={m} value={m}>
                            {m} minutes
                          </option>
                        ))}
                      </select>
                    </div>

                    <label className="flex items-center gap-2 text-sm font-semibold text-slate-800">
                      <input
                        type="checkbox"
                        checked={draft.wifiOnlySync}
                        onChange={(e) => setDraft({ ...draft, wifiOnlySync: e.target.checked })}
                        className="h-4 w-4"
                      />
                      Wi-Fi Only Sync
                    </label>

                    <label className="flex items-center gap-2 text-sm font-semibold text-slate-800">
                      <input
                        type="checkbox"
                        checked={draft.deleteRemovedBooks}
                        onChange={(e) => setDraft({ ...draft, deleteRemovedBooks: e.target.checked })}
                        className="h-4 w-4"
                      />
                      Remove Deleted Drive Books
                    </label>
                  </div>

                  <button
                    type="button"
                    disabled={Boolean(busyAction)}
                    onClick={() => saveDraftProfile(draft)}
                    className="w-full md:w-auto px-7 py-3.5 rounded-xl bg-navy hover:bg-[#0d2637] text-white font-bold text-base transition disabled:opacity-50"
                  >
                    {busyAction === "save-profile" ? "Saving..." : "Save Remote Settings"}
                  </button>
                </section>
              </div>
            )}
          </div>
        )}

        {/* ==================== TAB 2: ADMIN RELEASES ==================== */}
        {activeTab === "releases" && role === "admin" && (
          <div className="space-y-6">
            <section className="grid grid-cols-1 md:grid-cols-2 gap-5">
              <div className="bg-white border-2 border-navy rounded-2xl p-6 shadow-sm flex flex-col justify-between gap-4">
                <div>
                  <span className="inline-block px-3 py-1 rounded-full text-xs font-bold uppercase tracking-wide bg-emerald-100 text-emerald-900">
                    Public Channel (Default / Elderly Phones)
                  </span>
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

              <div className="bg-white border-2 border-amberWarm rounded-2xl p-6 shadow-sm flex flex-col justify-between gap-4">
                <div>
                  <span className="inline-block px-3 py-1 rounded-full text-xs font-bold uppercase tracking-wide bg-amber-100 text-amber-950">
                    Private Testing Channel (Linked Testers)
                  </span>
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
                          `Promote ${channels?.privateVersion} to ALL Public phones?`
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

            <section className="bg-white border-2 border-[#B5ACA0] rounded-2xl p-6 shadow-sm">
              <h2 className="text-xl font-bold text-navy mb-1">GitHub Releases</h2>
              <p className="text-sm text-slate-600 mb-4">
                Choose which built release is served to Private Testers and which is live for Public phones.
              </p>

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
                            : "No APK attached yet"}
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
                            if (window.confirm(`Publish ${rel.tagName} to ALL Public phones?`)) {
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
            </section>

            <section className="bg-white border-2 border-[#B5ACA0] rounded-2xl p-6 shadow-sm">
              <h2 className="text-xl font-bold text-navy mb-1">
                Linked Private Tester Phones ({channels?.linkedTesters?.length || 0})
              </h2>
              {!channels?.linkedTesters?.length ? (
                <p className="text-sm text-slate-600 mt-2">No private tester phones linked yet.</p>
              ) : (
                <div className="space-y-3 mt-3">
                  {channels.linkedTesters.map((tester) => (
                    <div
                      key={tester.deviceId}
                      className="border border-slate-200 rounded-xl p-4 flex flex-wrap items-center justify-between gap-3"
                    >
                      <div>
                        <p className="font-bold text-navy">{tester.deviceName}</p>
                        <p className="text-xs text-slate-600">
                          App v{tester.appVersion} • Linked {formatDate(tester.linkedAt)}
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

            <section className="bg-white border-2 border-[#B5ACA0] rounded-2xl p-6 shadow-sm space-y-3">
              <h2 className="text-lg font-bold text-navy">Generate Random Unguessable Code</h2>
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
        )}
      </div>
    </main>
  );
}
