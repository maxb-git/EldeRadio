import { NextResponse } from "next/server";
import { isAdminAuthenticated } from "@/lib/auth";
import { readChannelsConfig, writeChannelsConfig } from "@/lib/github";

export async function POST(request: Request) {
  if (!(await isAdminAuthenticated())) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  try {
    const body = (await request.json()) as {
      publicVersion?: string;
      privateVersion?: string;
    };

    const { config, sha } = await readChannelsConfig();
    const nextPublic =
      typeof body.publicVersion === "string" ? body.publicVersion.trim() : config.publicVersion;
    const nextPrivate =
      typeof body.privateVersion === "string" ? body.privateVersion.trim() : config.privateVersion;

    const updated = await writeChannelsConfig(
      {
        ...config,
        publicVersion: nextPublic,
        privateVersion: nextPrivate,
      },
      sha,
      `Control Centre: public=${nextPublic || "none"}, private=${nextPrivate || "none"}`
    );

    return NextResponse.json({ ok: true, channels: updated });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Failed to update channels";
    return NextResponse.json({ error: message }, { status: 500 });
  }
}
