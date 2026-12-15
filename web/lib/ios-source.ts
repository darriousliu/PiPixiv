import { siteConfig } from "./site";

export type IosSourceKind = "website" | "github";

export type SideloaderId =
  | "sidestore"
  | "livecontainer"
  | "altstore"
  | "feather"
  | "stikstore"
  | "trollapps";

export interface SideloaderEntry {
  id: SideloaderId;
  name: string;
  accent: string;
  featured?: boolean;
  buildHref: (sourceUrl: string) => string;
}

/** 官网动态源与 GitHub 静态源地址映射。 */
export const IOS_SOURCE_URLS: Record<IosSourceKind, string> = {
  website: siteConfig.links.iosSource,
  github: siteConfig.links.iosGithubSource,
};

/**
 * 支持一键导入的 iOS 侧载工具清单及其 URL Scheme 拼接规则。
 * 其中 SideStore / LiveContainer / AltStore / Feather / TrollApps 的 URL 参数保留明文地址以兼容既有解析器。
 */
export const SIDELOADERS: readonly SideloaderEntry[] = [
  {
    id: "sidestore",
    name: "SideStore",
    accent: "#7c5cff",
    featured: true,
    buildHref: (url) => `sidestore://source?url=${url}`,
  },
  {
    id: "livecontainer",
    name: "LiveContainer",
    accent: "#00a6fb",
    buildHref: (url) => `livecontainer://source?url=${url}`,
  },
  {
    id: "altstore",
    name: "AltStore Classic",
    accent: "#0ea5e9",
    buildHref: (url) => `altstore-classic://source?url=${url}`,
  },
  {
    id: "feather",
    name: "Feather",
    accent: "#f43f5e",
    buildHref: (url) => `feather://source/${url}`,
  },
  {
    id: "stikstore",
    name: "StikStore",
    accent: "#10b981",
    buildHref: (url) => `stikstore://add-source?url=${encodeURIComponent(url)}`,
  },
  {
    id: "trollapps",
    name: "TrollApps",
    accent: "#f59e0b",
    buildHref: (url) => `trollapps://add?url=${url}`,
  },
];

export function isSideloaderId(value: string | null | undefined): value is SideloaderId {
  return !!value && SIDELOADERS.some((item) => item.id === value);
}

export function isIosSourceKind(value: string | null | undefined): value is IosSourceKind {
  return value === "website" || value === "github";
}

export function buildSideloaderHref(id: SideloaderId, sourceUrl: string): string {
  const entry = SIDELOADERS.find((item) => item.id === id);
  return entry ? entry.buildHref(sourceUrl) : sourceUrl;
}
