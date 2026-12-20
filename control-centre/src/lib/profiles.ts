import crypto from "crypto";

export interface RemotePodcastFeed {
  id: string;
  feedUrl: string;
  customTitle: string;
  maxEpisodes: number;
}

export interface ListenerHeartbeat {
  deviceName: string;
  appVersion: string;
  bookCount: number;
  lastSyncSummary: string;
  seenAt: string;
}

export interface ListenerProfile {
  profileId: string;
  displayName: string;
  syncCode: string;
  configVersion: number;
  updatedAt: string;
  driveFolderId: string;
  driveApiKey: string;
  wifiOnlySync: boolean;
  deleteRemovedBooks: boolean;
  dailySyncHour: number;
  dailySyncMinute: number;
  sleepTimerEnabled: boolean;
  sleepWindowStartMinutes: number;
  sleepWindowEndMinutes: number;
  sleepDurationMinutes: number;
  releaseChannel: "public" | "private";
  podcastFeeds: RemotePodcastFeed[];
  lastHeartbeat: ListenerHeartbeat | null;
}

interface ProfilesFilePayload {
  profiles: ListenerProfile[];
}

interface EncryptedBlob {
  v: number;
  iv: string;
  tag: string;
  ciphertext: string;
}

const DEFAULT_REPO = "maxb-git/EldeRadio";
const DEFAULT_BRANCH = "main";
const PROFILES_PATH = "listener-profiles.enc.json";

function getRepo(): string {
  return (process.env.GITHUB_REPO || DEFAULT_REPO).trim();
}

function getBranch(): string {
  return (process.env.GITHUB_BRANCH || DEFAULT_BRANCH).trim();
}

function githubHeaders(): Record<string, string> {
  const headers: Record<string, string> = {
    Accept: "application/vnd.github+json",
    "User-Agent": "EldeRadio-ControlCentre/1.0",
  };
  const token = process.env.GITHUB_TOKEN?.trim();
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  return headers;
}

function deriveEncryptionKey(): Buffer {
  const secret = (process.env.PROFILE_ENCRYPTION_KEY || process.env.ADMIN_PASSWORD || "").trim();
  if (!secret) {
    throw new Error("ADMIN_PASSWORD (or PROFILE_ENCRYPTION_KEY) must be set in Vercel to encrypt caregiver profiles.");
  }
  return crypto.scryptSync(secret, "elderadio-profiles-v1-salt", 32);
}

function encryptPayload(payload: ProfilesFilePayload): EncryptedBlob {
  const key = deriveEncryptionKey();
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", key, iv);
  const plaintext = Buffer.from(JSON.stringify(payload), "utf8");
  const encrypted = Buffer.concat([cipher.update(plaintext), cipher.final()]);
  const tag = cipher.getAuthTag();
  return {
    v: 1,
    iv: iv.toString("base64"),
    tag: tag.toString("base64"),
    ciphertext: encrypted.toString("base64"),
  };
}

function decryptPayload(blob: EncryptedBlob): ProfilesFilePayload {
  const key = deriveEncryptionKey();
  const decipher = crypto.createDecipheriv(
    "aes-256-gcm",
    key,
    Buffer.from(blob.iv, "base64")
  );
  decipher.setAuthTag(Buffer.from(blob.tag, "base64"));
  const decrypted = Buffer.concat([
    decipher.update(Buffer.from(blob.ciphertext, "base64")),
    decipher.final(),
  ]);
  const parsed = JSON.parse(decrypted.toString("utf8")) as Partial<ProfilesFilePayload>;
  return {
    profiles: Array.isArray(parsed.profiles) ? parsed.profiles : [],
  };
}

export function generateSyncCode(): string {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789-_";
  const bytes = crypto.randomBytes(40);
  return Array.from(bytes, (b) => alphabet[b % alphabet.length]).join("");
}

export function feedIdForUrl(url: string): string {
  const hash = crypto
    .createHash("sha1")
    .update(url.trim().toLowerCase())
    .digest("hex")
    .slice(0, 16);
  return `rss_${hash}`;
}

export function extractDriveFolderId(input: string): string {
  const trimmed = input.trim();
  const foldersMatch = trimmed.match(/\/folders\/([a-zA-Z0-9_-]+)/);
  if (foldersMatch) return foldersMatch[1];
  const idParamMatch = trimmed.match(/[?&]id=([a-zA-Z0-9_-]+)/);
  if (idParamMatch) return idParamMatch[1];
  return trimmed;
}

export async function readListenerProfiles(): Promise<{
  profiles: ListenerProfile[];
  sha: string | null;
}> {
  const repo = getRepo();
  const branch = getBranch();
  const res = await fetch(
    `https://api.github.com/repos/${repo}/contents/${PROFILES_PATH}?ref=${encodeURIComponent(branch)}`,
    { headers: githubHeaders(), cache: "no-store" }
  );

  if (res.status === 404) {
    return { profiles: [], sha: null };
  }

  if (!res.ok) {
    throw new Error(`Failed to read ${PROFILES_PATH} from GitHub (HTTP ${res.status})`);
  }

  const json = (await res.json()) as { content: string; sha: string };
  const rawText = Buffer.from(json.content, "base64").toString("utf8");
  const blob = JSON.parse(rawText) as EncryptedBlob;
  const payload = decryptPayload(blob);
  return { profiles: payload.profiles, sha: json.sha };
}

export async function writeListenerProfiles(
  profiles: ListenerProfile[],
  previousSha: string | null,
  commitMessage: string
): Promise<ListenerProfile[]> {
  const token = process.env.GITHUB_TOKEN?.trim();
  if (!token) {
    throw new Error("GITHUB_TOKEN is not configured in Vercel.");
  }

  const encrypted = encryptPayload({ profiles });
  const contentB64 = Buffer.from(JSON.stringify(encrypted, null, 2) + "\n", "utf8").toString("base64");

  const repo = getRepo();
  const branch = getBranch();
  const body: Record<string, unknown> = {
    message: `${commitMessage} [skip ci]`,
    content: contentB64,
    branch,
  };
  if (previousSha) body.sha = previousSha;

  const res = await fetch(`https://api.github.com/repos/${repo}/contents/${PROFILES_PATH}`, {
    method: "PUT",
    headers: {
      ...githubHeaders(),
      "Content-Type": "application/json",
    },
    body: JSON.stringify(body),
  });

  if (!res.ok) {
    const errText = await res.text();
    throw new Error(`Failed to save ${PROFILES_PATH} (HTTP ${res.status}): ${errText}`);
  }

  return profiles;
}
