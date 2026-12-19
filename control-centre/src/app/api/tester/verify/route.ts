import { NextResponse } from "next/server";
import { verifyTesterCode } from "@/lib/auth";
import { readChannelsConfig, writeChannelsConfig } from "@/lib/github";

export async function POST(request: Request) {
  try {
    const body = (await request.json()) as {
      code?: string;
      deviceId?: string;
      deviceName?: string;
      appVersion?: string;
    };

    if (!process.env.TESTER_ACCESS_CODE || process.env.TESTER_ACCESS_CODE.trim().length < 16) {
      return NextResponse.json(
        { error: "Control Centre TESTER_ACCESS_CODE is not configured (must be at least 16 characters)." },
        { status: 500 }
      );
    }

    const code = body.code?.trim() || "";
    if (!verifyTesterCode(code)) {
      return NextResponse.json({ error: "Invalid private tester access code." }, { status: 401 });
    }

    const deviceId = (body.deviceId || "").trim().slice(0, 80);
    const deviceName = (body.deviceName || "Android Phone").trim().slice(0, 80);
    const appVersion = (body.appVersion || "unknown").trim().slice(0, 40);
    const now = new Date().toISOString();

    const { config, sha } = await readChannelsConfig();

    // Register or refresh the linked device in release-channels.json if GITHUB_TOKEN is set
    if (deviceId && process.env.GITHUB_TOKEN?.trim()) {
      const existing = config.linkedTesters.find((t) => t.deviceId === deviceId);
      const others = config.linkedTesters.filter((t) => t.deviceId !== deviceId);
      const updatedTesters = [
        {
          deviceId,
          deviceName,
          appVersion,
          linkedAt: existing?.linkedAt || now,
          lastSeenAt: now,
        },
        ...others,
      ].slice(0, 50);

      await writeChannelsConfig(
        { ...config, linkedTesters: updatedTesters },
        sha,
        `Control Centre: link private tester ${deviceName}`
      );
    }

    return NextResponse.json({
      ok: true,
      channel: "private",
      privateVersion: config.privateVersion,
      publicVersion: config.publicVersion,
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Verification failed";
    return NextResponse.json({ error: message }, { status: 500 });
  }
}
