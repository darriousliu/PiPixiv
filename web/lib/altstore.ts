import { cacheLife } from "next/cache";
import { getScreenshots, type PhoneShotId } from "./screenshots";
import { siteConfig } from "./site";

interface GitHubAsset {
  name: string;
  size: number;
  browser_download_url: string;
  digest?: string | null;
}

interface GitHubRelease {
  tag_name: string;
  draft: boolean;
  prerelease: boolean;
  published_at: string | null;
  created_at: string | null;
  body: string | null;
  assets: GitHubAsset[];
}

export interface AltStoreScreenshot {
  imageURL: string;
  width: number;
  height: number;
}

export interface AltStoreAppVersion {
  version: string;
  buildVersion: string;
  date: string;
  localizedDescription: string;
  downloadURL: string;
  size: number;
  minOSVersion: string;
  sha256?: string;
}

export interface AltStoreApp {
  name: string;
  bundleIdentifier: string;
  developerName: string;
  subtitle: string;
  localizedDescription: string;
  iconURL: string;
  tintColor: string;
  category: string;
  beta: boolean;
  version: string;
  versionDate: string;
  versionDescription: string;
  downloadURL: string;
  size: number;
  screenshotURLs: string[];
  screenshots: {
    iphone: AltStoreScreenshot[];
  };
  appPermissions: {
    entitlements: string[];
    privacy: Record<string, string>;
  };
  versions: AltStoreAppVersion[];
}

export interface AltStoreSource {
  name: string;
  identifier: string;
  subtitle: string;
  description: string;
  iconURL: string;
  website: string;
  tintColor: string;
  sourceURL: string;
  featuredApps: string[];
  apps: AltStoreApp[];
  news: unknown[];
}

const API = `https://api.github.com/repos/${siteConfig.repo}`;
const BUNDLE_IDENTIFIER = "com.mrl.pixiv.PiPixiv";
const SOURCE_IDENTIFIER = "com.mrl.pixiv.source";
const DEFAULT_MIN_OS_VERSION = "18.0";
const TINT_COLOR = "#1689DD";
const MIN_SUPPORTED_VERSION: readonly [number, number, number] = [2, 4, 0];

const SOURCE_SUBTITLE = "Open-source cross-platform third-party Pixiv client";
const SOURCE_DESCRIPTION =
  "Official AltStore / SideStore / LiveContainer source for PiPixiv — " +
  "an open-source third-party Pixiv client built with Compose Multiplatform. " +
  "Browse illustrations, manga, UGOIRA animations, and novels with AI translation, " +
  "multi-account support, and ECH networking.";
const APP_SUBTITLE = "Open-source third-party Pixiv client";
const APP_DESCRIPTION =
  "PiPixiv is an open-source third-party Pixiv client built with Compose Multiplatform.\n\n" +
  "• Illustrations, Manga & UGOIRA: Browse recommendations, rankings, following feeds, " +
  "and animations with original-quality and batch downloads.\n" +
  "• Novel Reader & AI Translation: Immersive reader with series TOC, bookmarks, TXT export, " +
  "and streaming AI translation (OpenAI, Claude, Gemini & compatible APIs).\n" +
  "• Multi-Account & Networking: Instant account switching, OAuth / Token / Cookie login, " +
  "ECH support, proxy settings, and built-in network check.\n" +
  "• Adaptive UI: Material 3 Expressive design with customizable themes, dark mode, and 13 languages.\n\n" +
  `Source code: ${siteConfig.links.github}`;

const APP_PRIVACY_PERMISSIONS: Record<string, string> = {
  NSLocalNetworkUsageDescription: "Allow connecting to AI services on your local network.",
  NSPhotoLibraryAddUsageDescription: "Allow saving downloaded images to your Photos.",
  NSPhotoLibraryUsageDescription: "Allow accessing to your Photos to manage saved images.",
};

const SOURCE_SCREENSHOT_IDS: readonly PhoneShotId[] = ["ranking", "detail", "novel", "search", "network"];

const SEMVER_TAG_RE = /^v(\d+)\.(\d+)\.(\d+)$/;
const SHA256_DIGEST_RE = /^sha256:([0-9a-fA-F]{64})$/;
const HEADING_RE = /^ {0,3}#{1,6}[ \t]+(.+?)\s*#*\s*$/;
const DIVIDER_RE = /^\s*(?:[-_*]\s*){3,}$/;
const SKIP_HEADING_RE = /^(?:[^\p{L}\p{N}]+)?(?:下载|Downloads?|Issue\s*(?:处理情况|Status))(?![A-Za-z0-9_])/iu;
const ENGLISH_ONLY_HEADING_RE = /^(?:[^\p{L}\p{N}]+)?English\s*$/iu;
const CHANGELOG_LINE_RE = /^\s*(?:\*\*)?(?:完整变更(?:\s*\/\s*Full Changelog)?|Full Changelog)(?!\w)/i;
const MARKDOWN_LINK_RE = /\[([^\]\n]+)\]\((https?:\/\/(?:[^()\s]|\([^()\s]*\))+)\)/g;
const BOLD_RE = /\*\*([^*\n]+)\*\*/g;
const INLINE_CODE_RE = /`([^`\n]+)`/g;
const BULLET_RE = /^(\s*)[-*+][ \t]+(.*)$/;

type Semver = readonly [number, number, number];

function parseSemverTag(tag: string): Semver | null {
  const match = SEMVER_TAG_RE.exec(tag.trim());
  if (!match) return null;
  return [Number(match[1]), Number(match[2]), Number(match[3])];
}

function compareSemver(a: Semver, b: Semver): number {
  if (a[0] !== b[0]) return a[0] - b[0];
  if (a[1] !== b[1]) return a[1] - b[1];
  return a[2] - b[2];
}

/** 按项目既有编码规则（X.Y.Z -> X*10000 + Y*100 + Z）计算 iOS 构建号。 */
function computeBuildVersion([major, minor, patch]: Semver): string {
  return String(major * 10000 + minor * 100 + patch);
}

function extractSha256(digest: string | null | undefined): string | undefined {
  if (!digest) return undefined;
  const match = SHA256_DIGEST_RE.exec(digest.trim());
  return match ? match[1].toLowerCase() : undefined;
}

function cleanInlineMarkdown(text: string): string {
  return text
    .replace(MARKDOWN_LINK_RE, "$1")
    .replace(BOLD_RE, "$1")
    .replace(INLINE_CODE_RE, "$1")
    .trim();
}

/** 清理 GitHub Release 正文中的下载表与 Issue 表格，保留中英文更新说明。 */
function cleanReleaseNotes(body: string | null | undefined, fallback: string): string {
  if (!body) return fallback;

  const normalized = body.replace(/\r\n/g, "\n").replace(/\r/g, "\n");
  const outLines: string[] = [];
  let skipSection = false;

  for (const rawLine of normalized.split("\n")) {
    const line = rawLine.trimEnd();
    const headingMatch = HEADING_RE.exec(line);
    if (headingMatch) {
      const headingText = cleanInlineMarkdown(headingMatch[1]);
      if (SKIP_HEADING_RE.test(headingText)) {
        skipSection = true;
        continue;
      }
      skipSection = false;
      if (ENGLISH_ONLY_HEADING_RE.test(headingText)) {
        continue;
      }
      if (outLines.length > 0 && outLines[outLines.length - 1] !== "") {
        outLines.push("");
      }
      outLines.push(headingText);
      continue;
    }

    if (DIVIDER_RE.test(line)) {
      skipSection = false;
      while (outLines.length > 0 && (outLines[outLines.length - 1] === "" || outLines[outLines.length - 1] === "────────")) {
        outLines.pop();
      }
      if (outLines.length > 0) {
        outLines.push("", "────────", "");
      }
      continue;
    }

    if (skipSection || CHANGELOG_LINE_RE.test(line)) {
      continue;
    }

    const stripped = line.trim();
    if (!stripped) {
      if (outLines.length > 0 && outLines[outLines.length - 1] !== "") {
        outLines.push("");
      }
      continue;
    }

    if (stripped.startsWith("|") || stripped.startsWith(">")) {
      continue;
    }

    const bulletMatch = BULLET_RE.exec(line);
    if (bulletMatch) {
      const content = cleanInlineMarkdown(bulletMatch[2]);
      if (content) {
        outLines.push(`${bulletMatch[1]}• ${content}`);
      }
      continue;
    }

    const cleaned = cleanInlineMarkdown(line);
    if (cleaned) {
      outLines.push(cleaned);
    }
  }

  while (outLines.length > 0 && (outLines[outLines.length - 1] === "" || outLines[outLines.length - 1] === "────────")) {
    outLines.pop();
  }
  while (outLines.length > 0 && (outLines[0] === "" || outLines[0] === "────────")) {
    outLines.shift();
  }

  return outLines.join("\n").trim() || fallback;
}

function githubHeaders(): HeadersInit {
  const headers: Record<string, string> = {
    Accept: "application/vnd.github+json",
    "X-GitHub-Api-Version": "2022-11-28",
    "User-Agent": "pipixiv-website",
  };
  if (process.env.GITHUB_TOKEN) {
    headers.Authorization = `Bearer ${process.env.GITHUB_TOKEN}`;
  }
  return headers;
}

async function fetchReleases(): Promise<GitHubRelease[] | null> {
  const all: GitHubRelease[] = [];
  for (let page = 1; page <= 5; page++) {
    try {
      const res = await fetch(`${API}/releases?per_page=100&page=${page}`, {
        headers: githubHeaders(),
      });
      if (!res.ok) return page === 1 ? null : all;
      const batch = (await res.json()) as GitHubRelease[];
      if (!Array.isArray(batch) || batch.length === 0) break;
      all.push(...batch);
      if (batch.length < 100) break;
    } catch {
      return page === 1 ? null : all;
    }
  }
  return all;
}

function getWebAssetMedia(): {
  iconURL: string;
  screenshotURLs: string[];
  screenshotsIphone: AltStoreScreenshot[];
} {
  const iconURL = new URL("/altstore-icon.png", siteConfig.url).toString();
  const phones = getScreenshots("en").phones;
  const screenshotsIphone: AltStoreScreenshot[] = SOURCE_SCREENSHOT_IDS.map((id) => {
    const shot = phones[id];
    return {
      imageURL: new URL(shot.src, siteConfig.url).toString(),
      width: shot.width,
      height: shot.height,
    };
  });
  return {
    iconURL,
    screenshotURLs: screenshotsIphone.map((shot) => shot.imageURL),
    screenshotsIphone,
  };
}

/** GitHub API 受限时回退读取仓库 master 分支上的静态 apps.json，并改写为官网源地址与媒体链接。 */
async function fetchStaticFallback(): Promise<AltStoreSource | null> {
  try {
    const res = await fetch(siteConfig.links.iosGithubSource, {
      headers: { "User-Agent": "pipixiv-website" },
    });
    if (!res.ok) return null;
    const data = (await res.json()) as AltStoreSource;
    if (!data || !Array.isArray(data.apps) || data.apps.length === 0) return null;

    const media = getWebAssetMedia();
    return {
      ...data,
      iconURL: media.iconURL,
      sourceURL: siteConfig.links.iosSource,
      apps: data.apps.map((app, index) =>
        index === 0
          ? {
              ...app,
              iconURL: media.iconURL,
              screenshotURLs: media.screenshotURLs,
              screenshots: {
                ...app.screenshots,
                iphone: media.screenshotsIphone,
              },
            }
          : app,
      ),
    };
  } catch {
    return null;
  }
}

/**
 * 动态生成兼容 AltStore / SideStore / LiveContainer 的软件源 JSON。
 * 默认每 15 分钟在后台刷新；若 GitHub API 暂不可用，则回退读取 master 分支静态源并缩短缓存时长。
 */
export async function getAltStoreSource(): Promise<AltStoreSource | null> {
  "use cache";

  const releases = await fetchReleases();
  if (!releases) {
    cacheLife("minutes");
    return await fetchStaticFallback();
  }

  const candidates: Array<{ semver: Semver; entry: AltStoreAppVersion }> = [];
  for (const release of releases) {
    if (release.draft || release.prerelease) continue;
    const semver = parseSemverTag(release.tag_name ?? "");
    if (!semver || compareSemver(semver, MIN_SUPPORTED_VERSION) < 0) continue;

    const ipa = (release.assets ?? []).find((asset) => asset.name.toLowerCase().endsWith(".ipa"));
    const date = release.published_at ?? release.created_at;
    if (!ipa?.browser_download_url || !ipa.size || ipa.size <= 0 || !date) continue;

    const version = `${semver[0]}.${semver[1]}.${semver[2]}`;
    const entry: AltStoreAppVersion = {
      version,
      buildVersion: computeBuildVersion(semver),
      date,
      localizedDescription: cleanReleaseNotes(release.body, `PiPixiv ${release.tag_name}`),
      downloadURL: ipa.browser_download_url,
      size: ipa.size,
      minOSVersion: DEFAULT_MIN_OS_VERSION,
    };
    const sha256 = extractSha256(ipa.digest);
    if (sha256) {
      entry.sha256 = sha256;
    }
    candidates.push({ semver, entry });
  }

  if (candidates.length === 0) {
    cacheLife("minutes");
    return await fetchStaticFallback();
  }

  cacheLife({
    stale: 300,
    revalidate: 900,
    expire: 86400,
  });

  candidates.sort((a, b) => compareSemver(b.semver, a.semver));
  const versions = candidates.map((item) => item.entry);
  const latest = versions[0];
  const media = getWebAssetMedia();

  return {
    name: siteConfig.name,
    identifier: SOURCE_IDENTIFIER,
    subtitle: SOURCE_SUBTITLE,
    description: SOURCE_DESCRIPTION,
    iconURL: media.iconURL,
    website: siteConfig.url,
    tintColor: TINT_COLOR,
    sourceURL: siteConfig.links.iosSource,
    featuredApps: [BUNDLE_IDENTIFIER],
    apps: [
      {
        name: siteConfig.name,
        bundleIdentifier: BUNDLE_IDENTIFIER,
        developerName: "darriousliu",
        subtitle: APP_SUBTITLE,
        localizedDescription: APP_DESCRIPTION,
        iconURL: media.iconURL,
        tintColor: TINT_COLOR,
        category: "entertainment",
        beta: false,
        version: latest.version,
        versionDate: latest.date,
        versionDescription: latest.localizedDescription,
        downloadURL: latest.downloadURL,
        size: latest.size,
        screenshotURLs: media.screenshotURLs,
        screenshots: {
          iphone: media.screenshotsIphone,
        },
        appPermissions: {
          entitlements: [],
          privacy: APP_PRIVACY_PERMISSIONS,
        },
        versions,
      },
    ],
    news: [],
  };
}
