import type { CSSProperties } from "react";
import { Icon } from "./Icon";
import styles from "./Features.module.css";

interface Bubble {
  source: string;
  output: string;
}

/**
 * 漫画翻译叠加层的示意：两格分镜里的气泡显示译文，定时淡出露出原文（对应应用里「轻点气泡偷看原图」）。
 * 纯 CSS 动画，无 JS 时停在译文；开启减弱动态效果时不播放。
 */
export function MangaDemo({
  bubbles,
  sourceLang,
  outputLang,
  views,
  badge,
}: {
  bubbles: Bubble[];
  /** 气泡原文的语言（BCP 47）。日文按竖排显示。 */
  sourceLang: string;
  /** 译文的语言，即页面语言。 */
  outputLang: string;
  /** 显示方式：叠加层 / 译文列表 / 原图，第一项为当前选中。 */
  views: string[];
  badge: string;
}) {
  return (
    <div className={styles.manga} aria-hidden="true">
      <div className={styles.tdHead}>
        {views.map((view, i) => (
          <span key={view} className={styles.tdTab} data-on={i === 0 || undefined}>
            {view}
          </span>
        ))}
        <span className={styles.tdBadge}>
          <Icon name="auto_awesome" />
          {badge}
        </span>
      </div>
      <div className={styles.mangaPage}>
        {bubbles.slice(0, 2).map((bubble, i) => (
          <div key={bubble.source} className={styles.mangaPanel}>
            <span className={styles.bubble} style={{ "--delay": `${i * 3}s` } as CSSProperties}>
              <span className={styles.bubbleSource} lang={sourceLang}>
                {bubble.source}
              </span>
              <span className={styles.bubbleOutput} lang={outputLang}>
                {bubble.output}
              </span>
            </span>
          </div>
        ))}
      </div>
    </div>
  );
}
