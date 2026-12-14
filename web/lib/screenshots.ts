import type { StaticImageData } from "next/image";
import type { Locale } from "@/i18n/config";

// 手机截图宽 1000px，桌面截图宽 1600px。每种界面语言一套。
import zhSearch from "@/assets/screenshots/zh/search.jpg";
import zhDetail from "@/assets/screenshots/zh/detail.jpg";
import zhRanking from "@/assets/screenshots/zh/ranking.jpg";
import zhTags from "@/assets/screenshots/zh/tags.jpg";
import zhSettings from "@/assets/screenshots/zh/settings.jpg";
import zhNetwork from "@/assets/screenshots/zh/network.jpg";
import zhNovel from "@/assets/screenshots/zh/novel.jpg";
import zhDesktopSearch from "@/assets/screenshots/zh/desktop-search.jpg";
import zhDesktopDetail from "@/assets/screenshots/zh/desktop-detail.jpg";
import zhDesktopNovel from "@/assets/screenshots/zh/desktop-novel.jpg";
import zhDesktopSettings from "@/assets/screenshots/zh/desktop-settings.jpg";

import enSearch from "@/assets/screenshots/en/search.jpg";
import enDetail from "@/assets/screenshots/en/detail.jpg";
import enRanking from "@/assets/screenshots/en/ranking.jpg";
import enTags from "@/assets/screenshots/en/tags.jpg";
import enSettings from "@/assets/screenshots/en/settings.jpg";
import enNetwork from "@/assets/screenshots/en/network.jpg";
import enDesktopSearch from "@/assets/screenshots/en/desktop-search.jpg";
import enDesktopDetail from "@/assets/screenshots/en/desktop-detail.jpg";
import enDesktopNovel from "@/assets/screenshots/en/desktop-novel.jpg";
import enDesktopSettings from "@/assets/screenshots/en/desktop-settings.jpg";

import twSearch from "@/assets/screenshots/zh-TW/search.jpg";
import twDetail from "@/assets/screenshots/zh-TW/detail.jpg";
import twRanking from "@/assets/screenshots/zh-TW/ranking.jpg";
import twTags from "@/assets/screenshots/zh-TW/tags.jpg";
import twSettings from "@/assets/screenshots/zh-TW/settings.jpg";
import twNetwork from "@/assets/screenshots/zh-TW/network.jpg";
import twDesktopSearch from "@/assets/screenshots/zh-TW/desktop-search.jpg";
import twDesktopDetail from "@/assets/screenshots/zh-TW/desktop-detail.jpg";
import twDesktopNovel from "@/assets/screenshots/zh-TW/desktop-novel.jpg";
import twDesktopSettings from "@/assets/screenshots/zh-TW/desktop-settings.jpg";

import jaSearch from "@/assets/screenshots/ja/search.jpg";
import jaDetail from "@/assets/screenshots/ja/detail.jpg";
import jaRanking from "@/assets/screenshots/ja/ranking.jpg";
import jaTags from "@/assets/screenshots/ja/tags.jpg";
import jaSettings from "@/assets/screenshots/ja/settings.jpg";
import jaNetwork from "@/assets/screenshots/ja/network.jpg";
import jaDesktopSearch from "@/assets/screenshots/ja/desktop-search.jpg";
import jaDesktopDetail from "@/assets/screenshots/ja/desktop-detail.jpg";
import jaDesktopNovel from "@/assets/screenshots/ja/desktop-novel.jpg";
import jaDesktopSettings from "@/assets/screenshots/ja/desktop-settings.jpg";

// 分享卡片图，1200×630。
import zhSocial from "@/assets/og/zh.jpg";
import twSocial from "@/assets/og/zh-TW.jpg";
import enSocial from "@/assets/og/en.jpg";
import jaSocial from "@/assets/og/ja.jpg";

/** 对应文案中 `screens.phones` 的键。 */
export type PhoneShotId = "search" | "detail" | "ranking" | "tags" | "settings" | "network" | "novel";
/** 对应文案中 `bigScreen.tabs` / `screens.desktop` 的键。 */
export type DesktopShotId = "search" | "detail" | "novel" | "settings";

export interface ScreenshotSet {
  phones: Record<PhoneShotId, StaticImageData>;
  /** 桌面端 / 平板截图。提供时才渲染大屏区块。 */
  desktop?: Record<DesktopShotId, StaticImageData>;
}

/** 完整的一套截图；其他语言缺少的截图都回退到这里。 */
const base: ScreenshotSet = {
  phones: {
    search: zhSearch,
    detail: zhDetail,
    ranking: zhRanking,
    tags: zhTags,
    settings: zhSettings,
    network: zhNetwork,
    novel: zhNovel,
  },
  desktop: {
    search: zhDesktopSearch,
    detail: zhDesktopDetail,
    novel: zhDesktopNovel,
    settings: zhDesktopSettings,
  },
};

/** 各语言的截图。缺少的部分回退到 `base`（中文界面）。 */
const overrides: Partial<Record<Locale, { phones?: Partial<ScreenshotSet["phones"]>; desktop?: ScreenshotSet["desktop"] }>> = {
  en: {
    phones: {
      search: enSearch,
      detail: enDetail,
      ranking: enRanking,
      tags: enTags,
      settings: enSettings,
      network: enNetwork,
      // 小说阅读器没有需要翻译的界面文字，因此复用中文截图（其他语言同理）。
    },
    desktop: {
      search: enDesktopSearch,
      detail: enDesktopDetail,
      novel: enDesktopNovel,
      settings: enDesktopSettings,
    },
  },
  "zh-TW": {
    phones: {
      search: twSearch,
      detail: twDetail,
      ranking: twRanking,
      tags: twTags,
      settings: twSettings,
      network: twNetwork,
    },
    desktop: {
      search: twDesktopSearch,
      detail: twDesktopDetail,
      novel: twDesktopNovel,
      settings: twDesktopSettings,
    },
  },
  ja: {
    phones: {
      search: jaSearch,
      detail: jaDetail,
      ranking: jaRanking,
      tags: jaTags,
      settings: jaSettings,
      network: jaNetwork,
    },
    desktop: {
      search: jaDesktopSearch,
      detail: jaDesktopDetail,
      novel: jaDesktopNovel,
      settings: jaDesktopSettings,
    },
  },
};

export function getScreenshots(locale: Locale): ScreenshotSet {
  const o = overrides[locale];
  return {
    phones: { ...base.phones, ...o?.phones },
    desktop: o?.desktop ?? base.desktop,
  };
}

const socialImages: Record<Locale, StaticImageData> = {
  zh: zhSocial,
  "zh-TW": twSocial,
  en: enSocial,
  ja: jaSocial,
};

/** 用于 Open Graph / Twitter 卡片的图片。 */
export function getSocialImage(locale: Locale): StaticImageData {
  return socialImages[locale];
}
