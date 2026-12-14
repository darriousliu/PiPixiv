import type { Locale } from "@/i18n/config";

const repo = "darriousliu/PiPixiv";
const github = `https://github.com/${repo}`;
const siteUrl = (process.env.NEXT_PUBLIC_SITE_URL || "https://pipixiv.com").replace(/\/$/, "");
const iosSource = `${siteUrl}/apps.json`;
const iosGithubSource = `https://raw.githubusercontent.com/${repo}/master/apps.json`;

export const siteConfig = {
  name: "PiPixiv",
  /** 站点的正式地址，用于 canonical、hreflang、Open Graph 和 sitemap。可用 NEXT_PUBLIC_SITE_URL 覆盖。 */
  url: siteUrl,
  repo,
  links: {
    github,
    releases: `${github}/releases`,
    latestRelease: `${github}/releases/latest`,
    issues: `${github}/issues`,
    telegram: "https://t.me/PiPixivChannel",
    iosSource,
    iosGithubSource,
    sideStoreSource: `sidestore://source?url=${encodeURIComponent(iosSource)}`,
  },
  readme: {
    zh: `${github}#readme`,
    "zh-TW": `${github}/blob/master/README-zh-TW.md`,
    en: `${github}/blob/master/README-en.md`,
    ja: `${github}/blob/master/README-ja.md`,
  } satisfies Record<Locale, string>,
  platformCount: 5,
  license: "Apache-2.0",
} as const;
