import crypto from "crypto";
import { cookies } from "next/headers";

const COOKIE_NAME = "elderadio_admin_session";

function safeEqual(a: string, b: string): boolean {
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

export function verifyAdminPassword(candidate: string): boolean {
  const expected = process.env.ADMIN_PASSWORD?.trim();
  if (!expected) return false;
  return safeEqual(candidate.trim(), expected);
}

export function verifyTesterCode(candidate: string): boolean {
  const expected = process.env.TESTER_ACCESS_CODE?.trim();
  if (!expected || expected.length < 16) return false;
  return safeEqual(candidate.trim(), expected);
}

export async function createAdminSession(): Promise<void> {
  const exp = Date.now() + 7 * 24 * 60 * 60 * 1000; // 7 days
  const token = signSessionToken(`admin:${exp}`);
  const jar = await cookies();
  jar.set(COOKIE_NAME, token, {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
    sameSite: "lax",
    path: "/",
    maxAge: 7 * 24 * 60 * 60,
  });
}

export async function clearAdminSession(): Promise<void> {
  const jar = await cookies();
  jar.delete(COOKIE_NAME);
}

export async function isAdminAuthenticated(): Promise<boolean> {
  const expected = process.env.ADMIN_PASSWORD?.trim();
  if (!expected) return false;

  const jar = await cookies();
  const raw = jar.get(COOKIE_NAME)?.value;
  if (!raw) return false;

  const dotIdx = raw.lastIndexOf(".");
  if (dotIdx <= 0) return false;

  const payload = raw.slice(0, dotIdx);
  const expectedToken = signSessionToken(payload);
  if (!safeEqual(raw, expectedToken)) return false;

  const parts = payload.split(":");
  const exp = Number(parts[1]);
  return Number.isFinite(exp) && Date.now() < exp;
}
