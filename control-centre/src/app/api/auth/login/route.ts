import { NextResponse } from "next/server";
import { createSession, verifyLoginPassword } from "@/lib/auth";

export async function POST(request: Request) {
  try {
    const body = (await request.json()) as { password?: string };
    const password = body.password || "";
    if (!process.env.ADMIN_PASSWORD && !process.env.CAREGIVER_PASSWORDS) {
      return NextResponse.json(
        { error: "ADMIN_PASSWORD is not configured in Vercel environment variables." },
        { status: 500 }
      );
    }
    const role = verifyLoginPassword(password);
    if (!role) {
      return NextResponse.json({ error: "Incorrect password." }, { status: 401 });
    }
    await createSession(role);
    return NextResponse.json({ ok: true, role });
  } catch {
    return NextResponse.json({ error: "Invalid request." }, { status: 400 });
  }
}
