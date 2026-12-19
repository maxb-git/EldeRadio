export interface LinkedTester {
  deviceId: string;
  deviceName: string;
  appVersion: string;
  linkedAt: string;
  lastSeenAt: string;
}

export interface ReleaseChannelsConfig {
  publicVersion: string;
  privateVersion: string;
  updatedAt: string;
  linkedTesters: LinkedTester[];
}

export interface ReleaseAssetInfo {
  name: string;
  size: number;
  downloadUrl: string;
}

export interface GitHubReleaseSummary {
  tagName: string;
  name: string;
  body: string;
  prerelease: boolean;
  draft: boolean;
  publishedAt: string;
  htmlUrl: string;
  apkAsset: ReleaseAssetInfo | null;
  sha256Asset: ReleaseAssetInfo | null;
}

const DEFAULT_REPO = "maxb-git/EldeRadio";
const DEFAULT_BRANCH = "main";
const CHANNELS_PATH = "release-channels.json";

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

export async function readChannelsConfig(): Promise<{
  config: ReleaseChannelsConfig;
  sha: string | null;
}> {
  const repo = getRepo();
  const branch = getBranch();
  const res = await fetch(
    `https://api.github.com/repos/${repo}/contents/${CHANNELS_PATH}?ref=${encodeURIComponent(branch)}`,
    {
      headers: githubHeaders(),
      cache: "no-store",
    }
  );

  if (res.status === 404) {
    return {
      config: {
        publicVersion: "",
        privateVersion: "",
        updatedAt: new Date().toISOString(),
        linkedTesters: [],
      },
      sha: null,
    };
  }

  if (!res.ok) {
    throw new Error(`Failed to read ${CHANNELS_PATH} from GitHub (HTTP ${res.status})`);
  }

  const json = (await res.json()) as { content: string; sha: string };
  const decoded = Buffer.from(json.content, "base64").toString("utf8");
  const parsed = JSON.parse(decoded) as Partial<ReleaseChannelsConfig>;

  return {
    config: {
      publicVersion: parsed.publicVersion || "",
      privateVersion: parsed.privateVersion || "",
      updatedAt: parsed.updatedAt || new Date().toISOString(),
      linkedTesters: Array.isArray(parsed.linkedTesters) ? parsed.linkedTesters : [],
    },
    sha: json.sha,
  };
}

export async function writeChannelsConfig(
  nextConfig: ReleaseChannelsConfig,
  previousSha: string | null,
  commitMessage: string
): Promise<ReleaseChannelsConfig> {
  const token = process.env.GITHUB_TOKEN?.trim();
  if (!token) {
    throw new Error(
      "GITHUB_TOKEN environment variable is not set in Vercel. Add a Fine-Grained GitHub PAT with Contents: Read & Write on maxb-git/EldeRadio."
    );
  }

  const repo = getRepo();
  const branch = getBranch();
  const normalized: ReleaseChannelsConfig = {
    ...nextConfig,
    updatedAt: new Date().toISOString(),
  };
  const contentB64 = Buffer.from(JSON.stringify(normalized, null, 2) + "\n", "utf8").toString("base64");

  const body: Record<string, unknown> = {
    message: `${commitMessage} [skip ci]`,
    content: contentB64,
    branch,
  };
  if (previousSha) {
    body.sha = previousSha;
  }

  const res = await fetch(`https://api.github.com/repos/${repo}/contents/${CHANNELS_PATH}`, {
    method: "PUT",
    headers: {
      ...githubHeaders(),
      "Content-Type": "application/json",
    },
    body: JSON.stringify(body),
  });

  if (!res.ok) {
    const errText = await res.text();
    throw new Error(`Failed to save ${CHANNELS_PATH} to GitHub (HTTP ${res.status}): ${errText}`);
  }

  return normalized;
}

interface RawGitHubAsset {
  name: string;
  size: number;
  browser_download_url: string;
}

interface RawGitHubRelease {
  tag_name: string;
  name?: string;
  body?: string;
  prerelease: boolean;
  draft: boolean;
  published_at?: string;
  html_url: string;
  assets?: RawGitHubAsset[];
}

export async function listGitHubReleases(): Promise<GitHubReleaseSummary[]> {
  const repo = getRepo();
  const res = await fetch(`https://api.github.com/repos/${repo}/releases?per_page=30`, {
    headers: githubHeaders(),
    cache: "no-store",
  });

  if (!res.ok) {
    throw new Error(`Failed to fetch GitHub releases (HTTP ${res.status})`);
  }

  const rawList = (await res.json()) as RawGitHubRelease[];
  return rawList
    .filter((r) => !r.draft)
    .map((r) => {
      const assets = r.assets || [];
      const apk =
        assets.find((a) => a.name.toLowerCase().endsWith(".apk") && a.name.toLowerCase().includes("release")) ||
        assets.find((a) => a.name.toLowerCase().endsWith(".apk")) ||
        null;
      const sha =
        (apk && assets.find((a) => a.name.toLowerCase() === `${apk.name.toLowerCase()}.sha256`)) ||
        assets.find((a) => a.name.toLowerCase().endsWith(".sha256")) ||
        null;

      return {
        tagName: r.tag_name,
        name: r.name || r.tag_name,
        body: r.body || "",
        prerelease: Boolean(r.prerelease),
        draft: Boolean(r.draft),
        publishedAt: r.published_at || "",
        htmlUrl: r.html_url,
        apkAsset: apk
          ? { name: apk.name, size: apk.size, downloadUrl: apk.browser_download_url }
          : null,
        sha256Asset: sha
          ? { name: sha.name, size: sha.size, downloadUrl: sha.browser_download_url }
          : null,
      };
    });
}
