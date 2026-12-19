import { NextResponse } from "next/server";
import { verifyTesterCode } from "@/lib/auth";
import { listGitHubReleases, readChannelsConfig } from "@/lib/github";

export async function GET(request: Request) {
  try {
    const url = new URL(request.url);
    const requestedChannel = url.searchParams.get("channel") === "private" ? "private" : "public";
    const testerCode = request.headers.get("x-tester-code")?.trim() || "";
    const deviceId = request.headers.get("x-device-id")?.trim() || "";

    const [{ config }, releases] = await Promise.all([
      readChannelsConfig(),
      listGitHubReleases(),
    ]);

    let effectiveChannel: "public" | "private" = "public";
    let revoked = false;

    if (requestedChannel === "private") {
      const codeValid = verifyTesterCode(testerCode);
      const hasLinkedList = config.linkedTesters.length > 0;
      const isListed = !deviceId || !hasLinkedList || config.linkedTesters.some((t) => t.deviceId === deviceId);

      if (codeValid && isListed) {
        effectiveChannel = "private";
      } else {
        effectiveChannel = "public";
        revoked = true;
      }
    }

    const targetTag =
      effectiveChannel === "private"
        ? config.privateVersion || config.publicVersion
        : config.publicVersion;

    if (!targetTag) {
      return NextResponse.json({
        channel: effectiveChannel,
        revoked,
        tagName: "",
        versionName: "",
        releaseNotes: "",
        apkUrl: "",
        apkName: "",
        apkSize: 0,
        sha256Url: "",
      });
    }

    const release = releases.find(
      (r) => r.tagName.toLowerCase() === targetTag.toLowerCase()
    );

    if (!release || !release.apkAsset) {
      return NextResponse.json(
        {
          channel: effectiveChannel,
          revoked,
          error: `Release ${targetTag} not found or has no APK asset attached yet.`,
        },
        { status: 404 }
      );
    }

    return NextResponse.json({
      channel: effectiveChannel,
      revoked,
      tagName: release.tagName,
      versionName: release.tagName.replace(/^v/i, ""),
      releaseNotes: release.body,
      apkUrl: release.apkAsset.downloadUrl,
      apkName: release.apkAsset.name,
      apkSize: release.apkAsset.size,
      sha256Url: release.sha256Asset?.downloadUrl || "",
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Update check failed";
    return NextResponse.json({ error: message }, { status: 500 });
  }
}
