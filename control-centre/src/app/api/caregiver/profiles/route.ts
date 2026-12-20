import { NextResponse } from "next/server";
import { isCaregiverOrAdminAuthenticated } from "@/lib/auth";
import {
  extractDriveFolderId,
  feedIdForUrl,
  generateSyncCode,
  ListenerProfile,
  readListenerProfiles,
  RemotePodcastFeed,
  writeListenerProfiles,
} from "@/lib/profiles";

export async function GET() {
  if (!(await isCaregiverOrAdminAuthenticated())) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  try {
    const { profiles } = await readListenerProfiles();
    return NextResponse.json({ profiles });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Failed to load listener profiles";
    return NextResponse.json({ error: message }, { status: 500 });
  }
}

export async function POST(request: Request) {
  if (!(await isCaregiverOrAdminAuthenticated())) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  try {
    const body = (await request.json()) as Partial<ListenerProfile> & {
      action?: "create" | "update" | "rotateSyncCode";
    };

    const { profiles, sha } = await readListenerProfiles();
    const now = new Date().toISOString();

    if (body.action === "create") {
      const displayName = (body.displayName || "Grandma's Phone").trim().slice(0, 60);
      const baseSlug =
        displayName
          .toLowerCase()
          .replace(/[^a-z0-9]+/g, "-")
          .replace(/^-|-$/g, "")
          .slice(0, 24) || "listener";

      let profileId = baseSlug;
      let counter = 2;
      while (profiles.some((p) => p.profileId === profileId)) {
        profileId = `${baseSlug}-${counter++}`;
      }

      const created: ListenerProfile = {
        profileId,
        displayName,
        syncCode: generateSyncCode(),
        configVersion: 1,
        updatedAt: now,
        driveFolderId: extractDriveFolderId(body.driveFolderId || ""),
        driveApiKey: (body.driveApiKey || "").trim(),
        wifiOnlySync: body.wifiOnlySync ?? true,
        deleteRemovedBooks: body.deleteRemovedBooks ?? true,
        dailySyncHour: Math.max(0, Math.min(23, Number(body.dailySyncHour ?? 2))),
        dailySyncMinute: Math.max(0, Math.min(59, Number(body.dailySyncMinute ?? 0))),
        sleepTimerEnabled: body.sleepTimerEnabled ?? true,
        sleepWindowStartMinutes: Number(body.sleepWindowStartMinutes ?? 20 * 60),
        sleepWindowEndMinutes: Number(body.sleepWindowEndMinutes ?? 6 * 60),
        sleepDurationMinutes: Math.max(1, Math.min(180, Number(body.sleepDurationMinutes ?? 10))),
        releaseChannel: body.releaseChannel === "private" ? "private" : "public",
        podcastFeeds: [],
        lastHeartbeat: null,
      };

      const nextList = [created, ...profiles];
      await writeListenerProfiles(nextList, sha, `Caregiver Portal: create profile ${profileId}`);
      return NextResponse.json({ ok: true, profile: created, profiles: nextList });
    }

    const profileId = (body.profileId || "").trim();
    const idx = profiles.findIndex((p) => p.profileId === profileId);
    if (idx < 0) {
      return NextResponse.json({ error: "Listener profile not found." }, { status: 404 });
    }

    const existing = profiles[idx];

    if (body.action === "rotateSyncCode") {
      const rotated: ListenerProfile = {
        ...existing,
        syncCode: generateSyncCode(),
        updatedAt: now,
      };
      const nextList = [...profiles];
      nextList[idx] = rotated;
      await writeListenerProfiles(nextList, sha, `Caregiver Portal: rotate sync code for ${profileId}`);
      return NextResponse.json({ ok: true, profile: rotated, profiles: nextList });
    }

    // Standard update
    const sanitizedFeeds: RemotePodcastFeed[] = Array.isArray(body.podcastFeeds)
      ? body.podcastFeeds
          .map((f) => {
            const rawUrl = (f.feedUrl || "").trim();
            if (!rawUrl) return null;
            const url =
              rawUrl.startsWith("http://") || rawUrl.startsWith("https://")
                ? rawUrl
                : `https://${rawUrl}`;
            return {
              id: f.id && f.id.startsWith("rss_") ? f.id : feedIdForUrl(url),
              feedUrl: url,
              customTitle: (f.customTitle || "").trim().slice(0, 80),
              maxEpisodes: Math.max(1, Math.min(20, Number(f.maxEpisodes || 5))),
            };
          })
          .filter((x): x is RemotePodcastFeed => x !== null)
      : existing.podcastFeeds;

    const updated: ListenerProfile = {
      ...existing,
      displayName: (body.displayName ?? existing.displayName).trim().slice(0, 60) || existing.displayName,
      configVersion: existing.configVersion + 1,
      updatedAt: now,
      driveFolderId:
        typeof body.driveFolderId === "string"
          ? extractDriveFolderId(body.driveFolderId)
          : existing.driveFolderId,
      driveApiKey:
        typeof body.driveApiKey === "string" ? body.driveApiKey.trim() : existing.driveApiKey,
      wifiOnlySync: body.wifiOnlySync ?? existing.wifiOnlySync,
      deleteRemovedBooks: body.deleteRemovedBooks ?? existing.deleteRemovedBooks,
      dailySyncHour: Math.max(0, Math.min(23, Number(body.dailySyncHour ?? existing.dailySyncHour))),
      dailySyncMinute: Math.max(0, Math.min(59, Number(body.dailySyncMinute ?? existing.dailySyncMinute))),
      sleepTimerEnabled: body.sleepTimerEnabled ?? existing.sleepTimerEnabled,
      sleepWindowStartMinutes: Math.max(
        0,
        Math.min(1439, Number(body.sleepWindowStartMinutes ?? existing.sleepWindowStartMinutes))
      ),
      sleepWindowEndMinutes: Math.max(
        0,
        Math.min(1439, Number(body.sleepWindowEndMinutes ?? existing.sleepWindowEndMinutes))
      ),
      sleepDurationMinutes: Math.max(
        1,
        Math.min(180, Number(body.sleepDurationMinutes ?? existing.sleepDurationMinutes))
      ),
      releaseChannel:
        body.releaseChannel === "private" || body.releaseChannel === "public"
          ? body.releaseChannel
          : existing.releaseChannel,
      podcastFeeds: sanitizedFeeds,
    };

    const nextList = [...profiles];
    nextList[idx] = updated;
    await writeListenerProfiles(nextList, sha, `Caregiver Portal: update profile ${profileId}`);
    return NextResponse.json({ ok: true, profile: updated, profiles: nextList });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Failed to save profile";
    return NextResponse.json({ error: message }, { status: 500 });
  }
}

export async function DELETE(request: Request) {
  if (!(await isCaregiverOrAdminAuthenticated())) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  try {
    const body = (await request.json()) as { profileId?: string };
    const profileId = (body.profileId || "").trim();
    if (!profileId) return NextResponse.json({ error: "Missing profileId" }, { status: 400 });

    const { profiles, sha } = await readListenerProfiles();
    const filtered = profiles.filter((p) => p.profileId !== profileId);
    await writeListenerProfiles(filtered, sha, `Caregiver Portal: delete profile ${profileId}`);
    return NextResponse.json({ ok: true, profiles: filtered });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Failed to delete profile";
    return NextResponse.json({ error: message }, { status: 500 });
  }
}
