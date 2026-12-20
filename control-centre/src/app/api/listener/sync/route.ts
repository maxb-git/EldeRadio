import { NextResponse } from "next/server";
import { safeEqual } from "@/lib/auth";
import { readListenerProfiles, writeListenerProfiles } from "@/lib/profiles";

/**
 * Called by a linked EldeRadio phone (e.g. Grandma's phone) at 2:00 AM nightly or on app open.
 * Verifies the unguessable per-profile syncCode, records a live heartbeat, and returns the
 * latest caregiver-managed settings & podcast list.
 */
export async function POST(request: Request) {
  try {
    const body = (await request.json()) as {
      profileId?: string;
      syncCode?: string;
      deviceName?: string;
      appVersion?: string;
      bookCount?: number;
      lastSyncSummary?: string;
    };

    const profileId = (body.profileId || "").trim().toLowerCase();
    const syncCode = (body.syncCode || "").trim();
    if (!profileId || syncCode.length < 16) {
      return NextResponse.json({ error: "Invalid Profile ID or Sync Key." }, { status: 400 });
    }

    const { profiles, sha } = await readListenerProfiles();
    const idx = profiles.findIndex((p) => p.profileId.toLowerCase() === profileId);
    if (idx < 0) {
      return NextResponse.json({ error: "Listener profile not found." }, { status: 404 });
    }

    const profile = profiles[idx];
    if (!safeEqual(syncCode, profile.syncCode)) {
      return NextResponse.json({ error: "Invalid Sync Key for this profile." }, { status: 401 });
    }

    // Update heartbeat (best-effort; at most once every 30 min to avoid noisy commits)
    const nowMs = Date.now();
    const lastSeenMs = profile.lastHeartbeat ? Date.parse(profile.lastHeartbeat.seenAt) : 0;
    const shouldWriteHeartbeat =
      Boolean(process.env.GITHUB_TOKEN?.trim()) &&
      (!lastSeenMs ||
        nowMs - lastSeenMs > 30 * 60 * 1000 ||
        profile.lastHeartbeat?.appVersion !== (body.appVersion || "") ||
        profile.lastHeartbeat?.bookCount !== Number(body.bookCount ?? 0));

    if (shouldWriteHeartbeat) {
      const nextList = [...profiles];
      nextList[idx] = {
        ...profile,
        lastHeartbeat: {
          deviceName: (body.deviceName || "Android Phone").trim().slice(0, 80),
          appVersion: (body.appVersion || "").trim().slice(0, 40),
          bookCount: Number(body.bookCount ?? 0),
          lastSyncSummary: (body.lastSyncSummary || "").trim().slice(0, 160),
          seenAt: new Date(nowMs).toISOString(),
        },
      };
      await writeListenerProfiles(
        nextList,
        sha,
        `Heartbeat: ${profile.profileId}`
      ).catch(() => {
        /* Heartbeat write is best-effort; still return config to the phone */
      });
    }

    return NextResponse.json({
      ok: true,
      profileId: profile.profileId,
      displayName: profile.displayName,
      configVersion: profile.configVersion,
      driveFolderId: profile.driveFolderId,
      driveApiKey: profile.driveApiKey,
      wifiOnlySync: profile.wifiOnlySync,
      deleteRemovedBooks: profile.deleteRemovedBooks,
      dailySyncHour: profile.dailySyncHour,
      dailySyncMinute: profile.dailySyncMinute,
      sleepTimerEnabled: profile.sleepTimerEnabled,
      sleepWindowStartMinutes: profile.sleepWindowStartMinutes,
      sleepWindowEndMinutes: profile.sleepWindowEndMinutes,
      sleepDurationMinutes: profile.sleepDurationMinutes,
      releaseChannel: profile.releaseChannel,
      podcastFeeds: profile.podcastFeeds,
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Remote sync failed";
    return NextResponse.json({ error: message }, { status: 500 });
  }
}
