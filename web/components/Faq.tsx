import type { Dictionary } from "@/i18n/dictionaries";
import { richText } from "@/lib/format";
import styles from "./Faq.module.css";

/** 答案按空行分段；每行都以 `1. ` 这样的序号开头的段落渲染为有序列表。 */
function Answer({ text }: { text: string }) {
  return text.split(/\n{2,}/).map((block, i) => {
    const lines = block.split("\n");
    if (lines.every((line) => /^\d+\.\s/.test(line))) {
      return (
        <ol key={i}>
          {lines.map((line, j) => (
            <li key={j}>{richText(line.replace(/^\d+\.\s+/, ""))}</li>
          ))}
        </ol>
      );
    }
    return <p key={i}>{richText(block)}</p>;
  });
}

export function Faq({ dict }: { dict: Dictionary["faq"] }) {
  return (
    <section className="section" id="faq">
      <div className="container container-narrow">
        <header className="section-head" data-reveal>
          <p className="eyebrow">{dict.eyebrow}</p>
          <h2 className="section-title">{dict.title}</h2>
        </header>
        <div className={styles.list}>
          {dict.items.map((item) => (
            <details key={item.id} id={`faq-${item.id}`} className={styles.item} data-reveal>
              <summary>
                {item.q}
                <span className={styles.toggle} aria-hidden="true" />
              </summary>
              <div className={styles.body}>
                <Answer text={item.a} />
              </div>
            </details>
          ))}
        </div>
      </div>
    </section>
  );
}
