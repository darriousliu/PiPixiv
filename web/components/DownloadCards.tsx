"use client";

import { useEffect, useRef, useState } from "react";
import { usePlatform, type Platform } from "@/lib/platform";
import { AndroidIcon, AppleIcon, LinuxIcon, WindowsIcon } from "./BrandIcons";
import styles from "./Download.module.css";

export interface DownloadAction {
  variant: "primary" | "soft";
  label: string;
  href: string;
  size?: string;
}

export interface DownloadCard {
  platform: Platform;
  title: string;
  requirement: string;
  actions: DownloadAction[];
}

export interface DownloadIosNote {
  platformLabel: string;
  copyLabel: string;
  copiedLabel: string;
  copyText: string;
  helpLabel: string;
  helpHref: string;
}

const LOGOS = {
  android: AndroidIcon,
  ios: AppleIcon,
  windows: WindowsIcon,
  macos: AppleIcon,
  linux: LinuxIcon,
} satisfies Record<Platform, unknown>;

/** 链接跳转到常见问题条目（<details>）时将其展开。 */
function openTarget(href: string) {
  if (!href.startsWith("#")) return;
  const target = document.getElementById(href.slice(1));
  if (target instanceof HTMLDetailsElement) target.open = true;
}

/** 复制指定文本到剪贴板，在缺少 Clipboard API 时退回到临时文本域。 */
async function copyToClipboard(text: string): Promise<boolean> {
  if (navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch {
      // 某些受限上下文下退回到 execCommand。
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

/** 各平台的下载卡片；识别出访客的平台后高亮对应卡片，并在宽屏居底、窄屏紧跟 iOS 卡片展示软件源提示。 */
export function DownloadCards({
  cards,
  recommendedLabel,
  iosNote,
}: {
  cards: DownloadCard[];
  recommendedLabel: string;
  iosNote: DownloadIosNote;
}) {
  const current = usePlatform();
  const [copied, setCopied] = useState(false);
  const timerRef = useRef<number | null>(null);

  useEffect(() => {
    return () => {
      if (timerRef.current !== null) window.clearTimeout(timerRef.current);
    };
  }, []);

  async function handleCopy() {
    const ok = await copyToClipboard(iosNote.copyText);
    if (!ok) return;
    setCopied(true);
    if (timerRef.current !== null) window.clearTimeout(timerRef.current);
    timerRef.current = window.setTimeout(() => {
      setCopied(false);
    }, 2000);
  }

  return (
    <div className={styles.grid}>
      {cards.map((card) => {
        const Logo = LOGOS[card.platform];
        const recommended = card.platform === current;
        return (
          <article
            key={card.platform}
            className={styles.card}
            data-platform={card.platform}
            data-recommended={recommended || undefined}
            data-reveal
          >
            <div className={styles.top}>
              <Logo className={styles.logo} />
              {recommended && <span className={styles.badge}>{recommendedLabel}</span>}
            </div>
            <h3>{card.title}</h3>
            <p className={styles.req}>
              {card.requirement.split(" · ").map((part) => (
                <span key={part}>{part}</span>
              ))}
            </p>
            <div className={styles.actions}>
              {card.actions.map((action) => (
                <a
                  key={action.label}
                  className={`btn btn-block ${action.variant === "primary" ? "btn-primary" : "btn-soft"}`}
                  href={action.href}
                >
                  <span>{action.label}</span>
                  {action.size && <small>{action.size}</small>}
                </a>
              ))}
            </div>
          </article>
        );
      })}

      <div className={styles.footnote} data-recommended={current === "ios" || undefined} data-reveal>
        <div className={styles.note}>
          <span className={styles.notePlatform}>
            <AppleIcon className={styles.noteIcon} />
            <b>{iosNote.platformLabel}</b>
          </span>
          <span className={`${styles.dot} ${styles.noteLeadDot}`} aria-hidden="true" />
          <span className={styles.noteActions}>
            <button
              type="button"
              className={styles.noteAction}
              data-copied={copied || undefined}
              onClick={() => void handleCopy()}
            >
              {copied ? iosNote.copiedLabel : iosNote.copyLabel}
            </button>
            <span className={styles.dot} aria-hidden="true" />
            <a
              className={styles.noteAction}
              href={iosNote.helpHref}
              onClick={() => openTarget(iosNote.helpHref)}
            >
              {iosNote.helpLabel}
            </a>
          </span>
        </div>
      </div>
    </div>
  );
}
