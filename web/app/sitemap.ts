import type { MetadataRoute } from "next";
import { localeMeta, locales } from "@/i18n/config";
import { siteConfig } from "@/lib/site";

export default function sitemap(): MetadataRoute.Sitemap {
  const pageUrl = (locale: string, path = "") => new URL(`/${locale}${path}`, siteConfig.url).toString();
  const homeLanguages = Object.fromEntries(locales.map((l) => [localeMeta[l].htmlLang, pageUrl(l)]));
  const sourceLanguages = Object.fromEntries(locales.map((l) => [localeMeta[l].htmlLang, pageUrl(l, "/source")]));

  return [
    ...locales.map((locale) => ({
      url: pageUrl(locale),
      changeFrequency: "weekly" as const,
      priority: 1,
      alternates: { languages: homeLanguages },
    })),
    ...locales.map((locale) => ({
      url: pageUrl(locale, "/source"),
      changeFrequency: "weekly" as const,
      priority: 0.7,
      alternates: { languages: sourceLanguages },
    })),
  ];
}
