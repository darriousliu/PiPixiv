import type { Metadata } from "next";
import { cacheLife } from "next/cache";
import { fallbackLocale, localeMeta, locales } from "@/i18n/config";
import { getDictionary, getLocale } from "@/i18n/dictionaries";
import { formatBytes } from "@/lib/format";
import { getLatestRelease } from "@/lib/github";
import { getSocialImage } from "@/lib/screenshots";
import { siteConfig } from "@/lib/site";
import { IosSourceHub } from "@/components/IosSourceHub";

async function currentYear() {
  "use cache";
  cacheLife("days");
  return new Date().getFullYear();
}

export async function generateMetadata(): Promise<Metadata> {
  const locale = await getLocale();
  const dict = await getDictionary(locale);
  const image = getSocialImage(locale);
  const languages: Record<string, string> = Object.fromEntries(
    locales.map((l) => [localeMeta[l].htmlLang, `/${l}/source`]),
  );

  return {
    title: dict.iosSource.meta.title,
    description: dict.iosSource.meta.description,
    alternates: {
      canonical: `/${locale}/source`,
      languages: { ...languages, "x-default": `/${fallbackLocale}/source` },
    },
    openGraph: {
      type: "website",
      siteName: siteConfig.name,
      title: dict.iosSource.meta.title,
      description: dict.iosSource.meta.description,
      url: `/${locale}/source`,
      locale: localeMeta[locale].ogLocale,
      alternateLocale: locales.filter((l) => l !== locale).map((l) => localeMeta[l].ogLocale),
      images: [{ url: image.src, width: image.width, height: image.height, alt: dict.iosSource.meta.title }],
    },
    twitter: {
      card: "summary_large_image",
      title: dict.iosSource.meta.title,
      description: dict.iosSource.meta.description,
      images: [{ url: image.src, alt: dict.iosSource.meta.title }],
    },
  };
}

export default async function IosSourcePage() {
  const locale = await getLocale();
  const [dict, release, year] = await Promise.all([
    getDictionary(locale),
    getLatestRelease(),
    currentYear(),
  ]);

  const iosAsset = release?.assets.ios;

  return (
    <>
      <a className="skip-link" href="#main">
        {dict.common.skipToContent}
      </a>
      <IosSourceHub
        locale={locale}
        dict={dict.iosSource}
        navDict={dict.nav}
        footerDict={dict.footer}
        localeOptions={locales.map((l) => ({
          locale: l,
          label: localeMeta[l].label,
          short: localeMeta[l].short,
        }))}
        latestTag={release?.tag ?? null}
        ipaHref={iosAsset?.url ?? siteConfig.links.latestRelease}
        ipaSize={iosAsset ? formatBytes(iosAsset.size) : null}
        githubUrl={siteConfig.links.github}
        releasesUrl={siteConfig.links.releases}
        telegramUrl={siteConfig.links.telegram}
        year={year}
      />
    </>
  );
}
