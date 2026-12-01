---
name: PiPixiv
colors:
  primary: "#6750A4"
material:
  scheme: { seed: "{colors.primary}", variant: tonal-spot, contrast: 0 }
---

# DESIGN

PiPixiv 设计的共享默认值。

- 完整规则见 [docs/design-language/design.md](docs/design-language/design.md)。
- 还没定下来的事项见 [docs/design-language/open-issues.md](docs/design-language/open-issues.md)。
- 落地样例是调试包「关于」里的「组件样张」页（`feature/setting/.../gallery/ComponentGalleryScreen.kt`）。新组件先对照样张，再写进页面。

| 项目 | 取值 |
| --- | --- |
| 风格 | Material 3 Expressive（`MaterialExpressiveTheme` + `MotionScheme.expressive()`） |
| 默认种子色 | `#6750A4`，即 Compose M3 Expressive 的基线配色（`expressiveLightColorScheme()` / `darkColorScheme()`） |
| 默认配色来源 | 跟随壁纸动态取色（`ThemeColor.DYNAMIC`）；平台没有动态取色时用基线配色 |
| 用户种子色 | 内置色板或自定义颜色，用 MaterialKolor 按 `TonalSpot` 生成，可选 `Neutral`、`Fidelity`；「墨」用单色方案 |
| 品牌字体 | 无；正文和界面文字使用默认字体，数字使用等宽数字 |

## 配色原则

- 种子色只用来生成一套标准 `ColorScheme`，交给 `MaterialExpressiveTheme`。组件直接消费默认颜色角色，不按亮暗模式写分支，也不写十六进制色值。
- 组件颜色只在规范列出的几处覆盖：独立内容卡（`workCardColors()`）、底部弹层里的操作行和菜单组（`surfaceContainerHigh`）、分段信息块（`groupContainer`）。原因见设计语言文档第 5 节。
