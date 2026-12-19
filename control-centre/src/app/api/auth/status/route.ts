import { NextResponse } from "next/server";
import { isAdminAuthenticated } from "@/lib/auth";

export async function GET() {
  const authenticated = await isAdminAuthenticated();
  return NextResponse.json({
    authenticated,
    envStatus: {
      hasAdminPassword: Boolean(process.env.ADMIN_PASSWORD?.trim()),
      hasTesterCode: Boolean(process.env.TESTER_ACCESS_CODE?.trim() && process.env.TESTER_ACCESS_CODE.trim().length >= 16),
      hasGithubToken: Boolean(process.env.GITHUB_TOKEN?.trim()),
      githubRepo: process.env.GITHUB_REPO || "maxb-git/EldeRadio",
    },
  });
}
