import { NextResponse } from "next/server";
import { isAdminAuthenticated } from "@/lib/auth";
import { listGitHubReleases, readChannelsConfig } from "@/lib/github";

export async function GET() {
  if (!(await isAdminAuthenticated())) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  try {
    const [{ config }, releases] = await Promise.all([
      readChannelsConfig(),
      listGitHubReleases(),
    ]);
    return NextResponse.json({
      channels: config,
      releases,
      testerCodeConfigured: Boolean(
        process.env.TESTER_ACCESS_CODE && process.env.TESTER_ACCESS_CODE.trim().length >= 16
      ),
      githubWriteConfigured: Boolean(process.env.GITHUB_TOKEN?.trim()),
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Failed to load Control Centre state";
    return NextResponse.json({ error: message }, { status: 500 });
  }
}
