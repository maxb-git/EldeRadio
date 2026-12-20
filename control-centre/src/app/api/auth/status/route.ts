import { NextResponse } from "next/server";
import { getSessionRole } from "@/lib/auth";

export async function GET() {
  const role = await getSessionRole();
  return NextResponse.json({
    authenticated: role !== null,
    role,
    envStatus: {
      hasAdminPassword: Boolean(process.env.ADMIN_PASSWORD?.trim()),
      hasCaregiverPasswords: Boolean(process.env.CAREGIVER_PASSWORDS?.trim()),
      hasTesterCode: Boolean(
        process.env.TESTER_ACCESS_CODE?.trim() && process.env.TESTER_ACCESS_CODE.trim().length >= 16
      ),
      hasGithubToken: Boolean(process.env.GITHUB_TOKEN?.trim()),
      githubRepo: process.env.GITHUB_REPO || "maxb-git/EldeRadio",
    },
  });
}
