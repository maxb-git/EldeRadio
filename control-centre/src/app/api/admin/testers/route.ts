import { NextResponse } from "next/server";
import { isAdminAuthenticated } from "@/lib/auth";
import { readChannelsConfig, writeChannelsConfig } from "@/lib/github";

export async function DELETE(request: Request) {
  if (!(await isAdminAuthenticated())) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  try {
    const body = (await request.json()) as { deviceId?: string };
    const deviceId = body.deviceId?.trim();
    if (!deviceId) {
      return NextResponse.json({ error: "Missing deviceId" }, { status: 400 });
    }

    const { config, sha } = await readChannelsConfig();
    const filtered = config.linkedTesters.filter((t) => t.deviceId !== deviceId);
    const updated = await writeChannelsConfig(
      { ...config, linkedTesters: filtered },
      sha,
      `Control Centre: revoke private tester ${deviceId.slice(0, 8)}`
    );

    return NextResponse.json({ ok: true, channels: updated });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Failed to revoke tester";
    return NextResponse.json({ error: message }, { status: 500 });
  }
}
