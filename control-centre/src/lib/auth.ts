import crypto from "crypto";
import { cookies } from "next/headers";

const COOKIE_NAME = "elderadio_session";

export type SessionRole = "admin" | "caregiver";

export function safeEqual(a: string, b: string): boolean {
  const bufA = Buffer.from(a, "utf8");
  const bufB = Buffer.from(b, "utf8");
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

function getSigningSecret(): string {
  return (
    process.env.SESSION_SECRET ||
    process.env.ADMIN_PASSWORD ||
    "elderadio-dev-secret-change-me"
  );
}

function signSessionToken(payload: string): string {
  const hmac = crypto
    .createHmac("sha256", getSigningSecret())
    .update(payload)
    .digest("hex");
  return `${payload}.${hmac}`;
}

export function verifyLoginPassword(candidate: string): SessionRole | null {
  const trimmed = candidate.trim();
  if (!trimmed) return null;

  const adminPw = process.env.ADMIN_PASSWORD?.trim();
  if (adminPw && safeEqual(trimmed, adminPw)) {
    return "admin";
  }

  const caregiverList = (process.env.CAREGIVER_PASSWORDS || "")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);

  for (const pw of caregiverList) {
    if (safeEqual(trimmed, pw)) {
      return "caregiver";
    }
  }
  return null;
}

export function verifyTesterCode(candidate: string): boolean {
  const expected = process.env.TESTER_ACCESS_CODE?.trim();
  if (!expected || expected.length < 16) return false;
  return safeEqual(candidate.trim(), expected);
}

export async function createSession(role: SessionRole): Promise<void> {
  const exp = Date.now() + 14 * 24 * 60 * 60 * 1000; // 14 days
  const token = signSessionToken(`${role}:${exp}`);
  const jar = await cookies();
  jar.set(COOKIE_NAME, token, {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
    sameSite: "lax",
    path: "/",
    maxAge: 14 * 24 * 60 * 60,
  });
}

export async function clearSession(): Promise<void> {
  const jar = await cookies();
  jar.delete(COOKIE_NAME);
}

export async function getSessionRole(): Promise<SessionRole | null> {
  if (!process.env.ADMIN_PASSWORD?.trim() && !process.env.CAREGIVER_PASSWORDS?.trim()) {
    return null;
  }

  const jar = await cookies();
  const raw = jar.get(COOKIE_NAME)?.value;
  if (!raw) return null;

  const dotIdx = raw.lastIndexOf(".");
  if (dotIdx <= 0) return null;

  const payload = raw.slice(0, dotIdx);
  const expectedToken = signSessionToken(payload);
  if (!safeEqual(raw, expectedToken)) return null;

  const [role, expStr] = payload.split(":");
  const exp = Number(expStr);
  if (!Number.isFinite(exp) || Date.now() >= exp) return null;
  if (role === "admin" || role === "caregiver") return role;
  return null;
}

export async function isAdminAuthenticated(): Promise<boolean> {
  return (await getSessionRole()) === "admin";
}

export async function isCaregiverOrAdminAuthenticated(): Promise<boolean> {
  const role = await getSessionRole();
  return role === "admin" || role === "caregiver";
}
