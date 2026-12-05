"use client";

import Image from "next/image";
import { useRouter } from "next/navigation";
import { useEffect, useLayoutEffect, useRef, useState, useSyncExternalStore } from "react";
import { LOCALE_COOKIE, type Locale } from "@/i18n/config";
import type { Dictionary } from "@/i18n/dictionaries";
import logo from "@/public/logo.svg";
import { GitHubIcon, TelegramIcon } from "./BrandIcons";
import { Icon } from "./Icon";
import styles from "./Nav.module.css";

const SECTIONS = ["features", "showcase", "download", "opensource", "faq"] as const;
const THEME_KEY = "pipixiv-theme";
const THEME_EVENT = "pipixiv-theme-change";

/* ---------- 滚动位置 ---------- */
function subscribeScroll(cb: () => void) {
  window.addEventListener("scroll", cb, { passive: true });
  return () => window.removeEventListener("scroll", cb);
}
const useScrolled = () =>
  useSyncExternalStore(subscribeScroll, () => window.scrollY > 12, () => false);

/* ---------- 主题 ---------- */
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

/** 访客再次打开 `/` 时，proxy.ts 会按这里记住的语言跳转。 */
function rememberLocale(locale: Locale) {
  document.cookie = `${LOCALE_COOKIE}=${locale}; path=/; max-age=31536000; samesite=lax`;
}

/* ---------- 切换语言时保持阅读位置 ---------- */
/** 视口顶部所在的区块，以及已滚过该区块高度的比例。 */
interface ScrollAnchor {
  id: string;
  progress: number;
}
let pendingAnchor: ScrollAnchor | null = null;

/** 上一种语言的页面会被隐藏保留，同一个 id 可能出现两次，只取可见的那个。 */
function visibleSections() {
  return Array.from(document.querySelectorAll<HTMLElement>("main section[id]")).filter(
    (el) => el.getClientRects().length > 0,
  );
}

/** 切换语言前记下当前阅读位置。 */
function captureAnchor() {
  pendingAnchor = null;
  for (const el of visibleSections()) {
    const { top, height } = el.getBoundingClientRect();
    if (top > 0) break;
    pendingAnchor = { id: el.id, progress: height > 0 ? Math.min(-top / height, 1) : 0 };
  }
}

/** 新语言的页面渲染后，滚回记下的位置。 */
function restoreAnchor() {
  const anchor = pendingAnchor;
  pendingAnchor = null;
  const el = anchor && visibleSections().find((s) => s.id === anchor.id);
  if (!anchor || !el) return;
  const { top, height } = el.getBoundingClientRect();
  window.scrollTo({ top: window.scrollY + top + anchor.progress * height, behavior: "instant" });
}

/* ---------- 当前区块 ---------- */
function useActiveSection() {
  const [active, setActive] = useState<string | null>(null);
  useEffect(() => {
    const targets = ["top", ...SECTIONS]
      .map((id) => document.getElementById(id))
      .filter((el): el is HTMLElement => !!el);
    const io = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) setActive(entry.target.id === "top" ? null : entry.target.id);
        }
      },
      { rootMargin: "-45% 0px -50% 0px" },
    );
    targets.forEach((el) => io.observe(el));
    return () => io.disconnect();
  }, []);
  return active;
}

interface LocaleOption {
  locale: Locale;
  label: string;
  short: string;
}

export function Nav({
  locale,
  dict,
  stars,
  localeOptions,
  githubUrl,
  telegramUrl,
}: {
  locale: Locale;
  dict: Dictionary["nav"];
  stars: string | null;
  localeOptions: LocaleOption[];
  githubUrl: string;
  telegramUrl: string;
}) {
  const scrolled = useScrolled();
  const theme = useTheme();
  const active = useActiveSection();
  const [menuOpen, setMenuOpen] = useState(false);
  const [langOpen, setLangOpen] = useState(false);
  const navRef = useRef<HTMLElement>(null);
  const router = useRouter();

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        setMenuOpen(false);
        setLangOpen(false);
      }
    };
    const onClick = (e: MouseEvent) => {
      if (!navRef.current?.contains(e.target as Node)) {
        setMenuOpen(false);
        setLangOpen(false);
      }
    };
    document.addEventListener("keydown", onKey);
    document.addEventListener("click", onClick);
    return () => {
      document.removeEventListener("keydown", onKey);
      document.removeEventListener("click", onClick);
    };
  }, []);

  useLayoutEffect(() => restoreAnchor(), [locale]);

  // 页内锚点（#faq 等）产生的历史记录不受 Next.js 管理，前进或后退到这些记录时它不会重新渲染。
  // 如果因此回到了另一种语言的地址，就整页重新加载。
  useEffect(() => {
    const onPopState = (e: PopStateEvent) => {
      if (e.state === null && window.location.pathname.split("/")[1] !== locale) {
        window.location.reload();
      }
    };
    window.addEventListener("popstate", onPopState);
    return () => window.removeEventListener("popstate", onPopState);
  }, [locale]);

  const switchLocale = (target: Locale) => {
    setLangOpen(false);
    if (target === locale) return;
    rememberLocale(target);
    captureAnchor();
    // 切换语言是客户端导航。关闭 Next.js 的自动滚动：它会对页面的每个顶层节点
    // 调用 scrollIntoView，叠加 `scroll-behavior: smooth` 后会滑到页面底部。
    router.push(`/${target}${window.location.hash}`, { scroll: false });
  };

  const current = localeOptions.find((o) => o.locale === locale);

  return (
    <header
      ref={navRef}
      className={styles.nav}
      data-scrolled={scrolled || undefined}
      data-open={menuOpen || undefined}
    >
      <nav className={styles.inner} aria-label={dict.label}>
        <a className={styles.brand} href="#top" aria-label={dict.home}>
          <Image src={logo} alt="" width={30} height={30} />
          <span>PiPixiv</span>
        </a>

        <ul className={styles.links} id="nav-links">
          {SECTIONS.map((id) => (
            <li key={id}>
              <a
                href={`#${id}`}
                data-active={active === id || undefined}
                onClick={() => setMenuOpen(false)}
              >
                {dict.links[id]}
              </a>
            </li>
          ))}
        </ul>

        <div className={styles.actions}>
          <div className={styles.lang}>
            <button
              type="button"
              className={styles.iconBtn}
              aria-label={dict.language}
              aria-haspopup="menu"
              aria-expanded={langOpen}
              onClick={() => setLangOpen((v) => !v)}
            >
              <Icon name="translate" />
              <span className={styles.langShort}>{current?.short}</span>
            </button>
            {langOpen && (
              <ul className={styles.langMenu} role="menu">
                {localeOptions.map((o) => (
                  <li key={o.locale} role="none">
                    <a
                      role="menuitemradio"
                      aria-checked={o.locale === locale}
                      href={`/${o.locale}`}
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
            aria-label={theme === "dark" ? dict.toLight : dict.toDark}
            onClick={() => setTheme(theme === "dark" ? "light" : "dark")}
          >
            <Icon name={theme === "dark" ? "light_mode" : "dark_mode"} />
          </button>

          <a
            className={styles.iconBtn}
            href={telegramUrl}
            target="_blank"
            rel="noopener"
            aria-label={dict.telegramLabel}
            title={dict.telegramLabel}
          >
            <TelegramIcon />
          </a>

          <a
            className={styles.ghBtn}
            href={githubUrl}
            target="_blank"
            rel="noopener"
            aria-label={dict.starLabel}
          >
            <GitHubIcon className={styles.ghIcon} />
            <span className={styles.ghLabel}>{dict.star}</span>
            {stars && <span className={styles.ghCount}>{stars}</span>}
          </a>

          <a className={`btn btn-primary btn-sm ${styles.cta}`} href="#download">
            {dict.download}
          </a>

          <button
            type="button"
            className={`${styles.iconBtn} ${styles.menuBtn}`}
            aria-expanded={menuOpen}
            aria-controls="nav-links"
            aria-label={menuOpen ? dict.closeMenu : dict.openMenu}
            onClick={() => setMenuOpen((v) => !v)}
          >
            <Icon name={menuOpen ? "close" : "menu"} />
          </button>
        </div>
      </nav>
    </header>
  );
}
