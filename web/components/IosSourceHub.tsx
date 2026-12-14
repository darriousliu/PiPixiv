"use client";

import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState, useSyncExternalStore, type CSSProperties } from "react";
import { LOCALE_COOKIE, type Locale } from "@/i18n/config";
import type { Dictionary } from "@/i18n/dictionaries";
import { fill } from "@/lib/format";
import {
  IOS_SOURCE_URLS,
  SIDELOADERS,
  buildSideloaderHref,
  isIosSourceKind,
  isSideloaderId,
  type IosSourceKind,
  type SideloaderId,
} from "@/lib/ios-source";
import { usePlatform } from "@/lib/platform";
import logo from "@/public/logo.svg";
import { AppleIcon } from "./BrandIcons";
import { Icon } from "./Icon";
import styles from "./IosSourceHub.module.css";

const THEME_KEY = "pipixiv-theme";
const THEME_EVENT = "pipixiv-theme-change";

type Theme = "light" | "dark";

function subscribeTheme(cb: () => void) {
  const mq = window.matchMedia("(prefers-color-scheme: dark)");
  mq.addEventListener("change", cb);
  window.addEventListener(THEME_EVENT, cb);
  return () => {
    mq.removeEventListener("change", cb);
    window.removeEventListener(THEME_EVENT, cb);
  };
}

function readTheme(): Theme {
  const explicit = document.documentElement.getAttribute("data-theme");
  if (explicit === "light" || explicit === "dark") return explicit;
  return window.matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
}

const useTheme = () => useSyncExternalStore(subscribeTheme, readTheme, () => "light" as Theme);

function setTheme(theme: Theme) {
  document.documentElement.setAttribute("data-theme", theme);
  try {
    localStorage.setItem(THEME_KEY, theme);
  } catch {
    /* 存储不可用 */
  }
  window.dispatchEvent(new Event(THEME_EVENT));
}

function rememberLocale(locale: Locale) {
  document.cookie = `${LOCALE_COOKIE}=${locale}; path=/; max-age=31536000; samesite=lax`;
}

const subscribeNoop = () => () => {};

/** 读取 URL 查询参数中的初始软件源选择（如 `?source=github`）。 */
function readInitialSourceFromQuery(): IosSourceKind {
  const raw = new URLSearchParams(window.location.search).get("source")?.toLowerCase();
  return isIosSourceKind(raw) ? raw : "website";
}

const useQuerySourceKind = () =>
  useSyncExternalStore(subscribeNoop, readInitialSourceFromQuery, () => "website" as IosSourceKind);

async function copyToClipboard(text: string): Promise<boolean> {
  if (navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch {
      // 受限环境下退回到 execCommand。
    }
  }
  const textarea = document.createElement("textarea");
  textarea.value = text;
  textarea.setAttribute("readonly", "");
  textarea.style.position = "fixed";
  textarea.style.opacity = "0";
  document.body.appendChild(textarea);
  textarea.select();
  const ok = document.execCommand("copy");
  textarea.remove();
  return ok;
}

/** 轻量复制图标，避免扩展 Material Symbols 字体子集。 */
function CopyIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <rect x="9" y="9" width="13" height="13" rx="2" ry="2" />
      <path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" />
    </svg>
  );
}

const MONOGRAMS: Record<SideloaderId, string> = {
  sidestore: "SS",
  livecontainer: "LC",
  altstore: "AS",
  feather: "F",
  stikstore: "ST",
  trollapps: "TA",
};

interface LocaleOption {
  locale: Locale;
  label: string;
  short: string;
}

export function IosSourceHub({
  locale,
  dict,
  navDict,
  footerDict,
  localeOptions,
  latestTag,
  ipaHref,
  ipaSize,
  githubUrl,
  releasesUrl,
  telegramUrl,
  year,
}: {
  locale: Locale;
  dict: Dictionary["iosSource"];
  navDict: Dictionary["nav"];
  footerDict: Dictionary["footer"];
  localeOptions: LocaleOption[];
  latestTag: string | null;
  ipaHref: string;
  ipaSize: string | null;
  githubUrl: string;
  releasesUrl: string;
  telegramUrl: string;
  year: number;
}) {
  const router = useRouter();
  const theme = useTheme();
  const platform = usePlatform();
  const querySourceKind = useQuerySourceKind();
  const [selectedKind, setSelectedKind] = useState<IosSourceKind | null>(null);
  const [copied, setCopied] = useState(false);
  const [langOpen, setLangOpen] = useState(false);
  const headerRef = useRef<HTMLElement>(null);
  const copyTimerRef = useRef<number | null>(null);

  const sourceKind = selectedKind ?? querySourceKind;
  const sourceUrl = IOS_SOURCE_URLS[sourceKind];
  const currentLocale = localeOptions.find((o) => o.locale === locale);
  const showDesktopHint = platform !== null && platform !== "ios";

  // 支持可选直达参数（如 `/source?r=sidestore`），首帧绘制后唤起对应侧载工具。
  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const targetTool = params.get("r")?.toLowerCase();
    if (!isSideloaderId(targetTool)) return;
    const kindParam = params.get("source")?.toLowerCase();
    const kind: IosSourceKind = isIosSourceKind(kindParam) ? kindParam : "website";
    const href = buildSideloaderHref(targetTool, IOS_SOURCE_URLS[kind]);
    let timerId = 0;
    const rafId = window.requestAnimationFrame(() => {
      timerId = window.setTimeout(() => {
        window.location.replace(href);
      }, 60);
    });
    return () => {
      window.cancelAnimationFrame(rafId);
      window.clearTimeout(timerId);
    };
  }, []);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setLangOpen(false);
    };
    const onClick = (e: MouseEvent) => {
      if (!headerRef.current?.contains(e.target as Node)) setLangOpen(false);
    };
    document.addEventListener("keydown", onKey);
    document.addEventListener("click", onClick);
    return () => {
      document.removeEventListener("keydown", onKey);
      document.removeEventListener("click", onClick);
      if (copyTimerRef.current !== null) window.clearTimeout(copyTimerRef.current);
    };
  }, []);

  const switchLocale = (target: Locale) => {
    setLangOpen(false);
    if (target === locale) return;
    rememberLocale(target);
    const query = window.location.search;
    router.push(`/${target}/source${query}`, { scroll: false });
  };

  async function handleCopy() {
    const ok = await copyToClipboard(sourceUrl);
    if (!ok) return;
    setCopied(true);
    if (copyTimerRef.current !== null) window.clearTimeout(copyTimerRef.current);
    copyTimerRef.current = window.setTimeout(() => {
      setCopied(false);
    }, 2000);
  }

  return (
    <div className={styles.page}>
      <div className={styles.glow} aria-hidden="true" />

      <header ref={headerRef} className={styles.header}>
        <nav className={styles.headerInner} aria-label={navDict.label}>
          <Link className={styles.brand} href={`/${locale}`} aria-label={navDict.home}>
            <Image src={logo} alt="" width={30} height={30} />
            <span>PiPixiv</span>
          </Link>

          <div className={styles.headerActions}>
            <div className={styles.lang}>
              <button
                type="button"
                className={styles.iconBtn}
                aria-label={navDict.language}
                aria-haspopup="menu"
                aria-expanded={langOpen}
                onClick={() => setLangOpen((v) => !v)}
              >
                <Icon name="translate" />
                <span className={styles.langShort}>{currentLocale?.short}</span>
              </button>
              {langOpen && (
                <ul className={styles.langMenu} role="menu">
                  {localeOptions.map((o) => (
                    <li key={o.locale} role="none">
                      <a
                        role="menuitemradio"
                        aria-checked={o.locale === locale}
                        href={`/${o.locale}/source`}
                        hrefLang={o.locale}
                        lang={o.locale}
                        onClick={(e) => {
                          e.preventDefault();
                          switchLocale(o.locale);
                        }}
                      >
                        <span>{o.label}</span>
                        {o.locale === locale && <Icon name="check" />}
                      </a>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <button
              type="button"
              className={styles.iconBtn}
              aria-label={theme === "dark" ? navDict.toLight : navDict.toDark}
              onClick={() => setTheme(theme === "dark" ? "light" : "dark")}
            >
              <Icon name={theme === "dark" ? "light_mode" : "dark_mode"} />
            </button>

            <Link className={styles.backLink} href={`/${locale}`}>
              {dict.backHome}
            </Link>
          </div>
        </nav>
      </header>

      <main id="main" className={styles.main}>
        <section className={styles.hero}>
          <div className={styles.appIconWrap}>
            <Image src={logo} alt="PiPixiv" width={68} height={68} className={styles.appIcon} priority />
          </div>
          <div>
            <p className={`eyebrow ${styles.eyebrow}`}>{dict.eyebrow}</p>
          </div>
          <h1 className={styles.heroTitle}>{dict.title}</h1>
          <p className={styles.heroLead}>{dict.lead}</p>

          <div className={styles.metaPill}>
            {latestTag && (
              <>
                <b>{fill(dict.latestVersion, { version: latestTag })}</b>
                <span className={styles.metaDot} aria-hidden="true" />
              </>
            )}
            <span>{dict.requirement}</span>
          </div>
        </section>

        <section className={styles.panel} aria-labelledby="ios-source-tools-heading">
          <div className={styles.sectionLabel}>
            <span>{dict.sourceLabel}</span>
          </div>

          <div className={styles.sourceSwitch} role="group" aria-label={dict.sourceLabel}>
            {(["website", "github"] as const).map((kind) => {
              const meta = dict.sources[kind];
              const active = sourceKind === kind;
              return (
                <button
                  key={kind}
                  type="button"
                  className={styles.sourceTab}
                  aria-pressed={active}
                  onClick={() => {
                    setSelectedKind(kind);
                    setCopied(false);
                  }}
                >
                  <span>{meta.label}</span>
                  <span className={styles.tabBadge}>{meta.badge}</span>
                </button>
              );
            })}
          </div>
          <p className={styles.sourceNote}>{dict.sources[sourceKind].note}</p>

          {showDesktopHint && (
            <p className={styles.desktopHint} role="note">
              <AppleIcon className={styles.desktopHintIcon} />
              <span>{dict.desktopHint}</span>
            </p>
          )}

          <div className={styles.toolsBlock}>
            <div className={styles.sectionLabel}>
              <h2 id="ios-source-tools-heading" style={{ fontSize: "inherit", fontWeight: "inherit" }}>
                {dict.toolsLabel}
              </h2>
            </div>

            <div className={styles.toolGrid}>
              {SIDELOADERS.map((tool) => (
                <a
                  key={tool.id}
                  className={styles.toolCard}
                  href={tool.buildHref(sourceUrl)}
                  data-featured={tool.featured || undefined}
                  aria-label={fill(dict.openIn, { name: tool.name })}
                >
                  <span
                    className={styles.toolMonogram}
                    style={{ "--accent": tool.accent } as CSSProperties}
                    aria-hidden="true"
                  >
                    {MONOGRAMS[tool.id]}
                  </span>
                  <span className={styles.toolBody}>
                    <span className={styles.toolHead}>
                      <span className={styles.toolName}>{tool.name}</span>
                      {tool.featured && <span className={styles.toolFeatured}>{dict.featuredBadge}</span>}
                    </span>
                    <span className={styles.toolDesc}>{dict.tools[tool.id]}</span>
                  </span>
                  <Icon name="arrow_forward" className={styles.toolArrow} />
                </a>
              ))}
            </div>
          </div>
        </section>

        <section className={styles.panel} aria-labelledby="ios-source-manual-heading">
          <h2 id="ios-source-manual-heading" className={styles.manualTitle}>
            {dict.manualTitle}
          </h2>
          <p className={styles.manualSteps}>{dict.manualSteps}</p>

          <div className={styles.urlBox}>
            <code className={styles.urlCode}>{sourceUrl}</code>
            <button
              type="button"
              className={`btn btn-primary ${styles.copyBtn}`}
              data-copied={copied || undefined}
              onClick={() => void handleCopy()}
            >
              {copied ? <Icon name="check" /> : <CopyIcon />}
              <span>{copied ? dict.copied : dict.copy}</span>
            </button>
          </div>

          <div className={styles.extraActions}>
            <a className="btn btn-soft btn-sm" href={ipaHref}>
              <Icon name="download" />
              <span>{dict.downloadIpa}</span>
              {ipaSize && <small>{ipaSize}</small>}
            </a>
            <a className="btn btn-soft btn-sm" href={sourceUrl} target="_blank" rel="noopener">
              <span>{dict.viewJson}</span>
            </a>
          </div>
        </section>
      </main>

      <footer className={styles.footer}>
        <div className={styles.footerInner}>
          <span>
            © {year} PiPixiv · {footerDict.license}
          </span>
          <div className={styles.footerLinks}>
            <Link href={`/${locale}`}>{dict.backHome}</Link>
            <a href={githubUrl} target="_blank" rel="noopener">
              {footerDict.repo}
            </a>
            <a href={releasesUrl} target="_blank" rel="noopener">
              {footerDict.releases}
            </a>
            <a href={telegramUrl} target="_blank" rel="noopener">
              {footerDict.telegram}
            </a>
          </div>
        </div>
      </footer>
    </div>
  );
}
