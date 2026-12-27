# 全屏图片预览翻页方式、分辨率选项与桌面快捷键统一设计

> 状态：已定稿（基于 `develop` `937406c2c` 核实，5 项待定问题与桌面快捷键方案均已确认，本次不改业务代码）。
> 来源：社区用户（`shiyu shiyu`）两条桌面端全屏看图建议，以及本次顺带收口的桌面端快捷键规范：
> 1. 「点击详细图，图片全屏后，若查看多图信息，无法在图片全屏时查看剩下的图片。建议添加滚轮，鼠标左右键，点击左右剪头等多个翻页方式自选」
> 2. 「建议添加可改变全屏显示图片的分辨率的选项」
> 3. 全应用桌面端快捷键修饰键守卫与触发口径统一（独立前置提交）。
>
> 文中「现状」均基于当前 `develop`（`937406c2c`，已包含宽屏作品详情三栏布局与作品多选批量下载等近期变更）核实。实施前如代码继续演进，以实际代码为准。

---

## 0. 背景

桌面端用户点击多图作品进入全屏预览（`ImagePreviewScreen`）后，面临两个直接痛点，同时全应用现有桌面快捷键也存在口径分裂问题：

1. **多图翻页困难**：全屏页只依赖触屏风格的 `HorizontalPager` 横向滑动。桌面端没有左右翻页按钮、未接入键盘方向键与图片缩放快捷键，滚轮被缩放组件默认占用，鼠标点按与侧键也无法切页，导致用户感觉「全屏后看不到剩下的图片」。
2. **全屏画质固定为原图、无法自选**：详情页已经有「预览图片质量（中等/高/原图）」设置，但进入全屏预览一律强制拉取 `original` 原图。对大尺寸多图作品或网络较慢的环境，全屏打开等待时间长、流量和内存开销大；用户希望全屏预览也能按需选择默认分辨率，并在看图页内直接切换三档画质。
3. **桌面端现有快捷键口径不统一**：`DesktopUiScale`、`IllustBatchSelectionHost`、`keyboardScrollerController`、`BackToTopButton` 与 `EscBackHandler` 各自处理修饰键与触发时机，缺少统一守卫；且顶层 `Cmd/Ctrl + =/-/0` 已用于全局应用 UI 缩放，需在全屏看图接入前明确分层避免语义冲突。

### 不在范围内

- 改造详情页非全屏的图片浏览方式（单栏/双栏/三栏内的垂直滚动主图列表保持不变）。
- 动图（Ugoira）进入全屏预览（动图仍在详情页内播放）。
- 全屏预览新增滤镜、旋转或裁切编辑功能。
- 修改「下载原图」、多选批量下载、下载管理页或「另存为」的画质（下载始终保存原图，不受全屏显示分辨率影响）。
- 大幅改动 `BackToTopButton` 既有 `R` 键回顶/刷新功能（本次仅补齐无修饰键守卫）。

---

## 1. 关键决策（已全部确认）

| # | 决策 | 原因 |
|---|---|---|
| 1 | **全局桌面快捷键卫生收口做独立前置提交** | 先统一平台主修饰键判定、裸键无修饰键守卫与 `LocalKeyEventFlow` 安全默认值，避免与全屏看图业务变更混在同一个提交中 |
| 2 | **全应用 UI 缩放与全屏图片缩放清晰分层**：`Cmd/Ctrl + =/-/0` 始终为全局应用 UI 缩放；全屏页内无修饰键 `=`(`+`)/`-`/`0` 缩放与重置当前图片 | 避免劫持顶层 `onPreviewKeyEvent` 既有的全局 UI 缩放语义，同时让全屏看图具备开箱即用的键盘缩放与一键复位 |
| 3 | **翻页宿主独立拆文件 `ImagePreviewPagerHost.kt`**，统一包裹普通预览与漫画翻译预览，并集中托管每页 `CoilZoomState` 生命周期 | 避免 `PlainImagePreviewContent` 与 `ArtworkMangaImagePreview` 行为分叉，并符合 `AGENTS.md` 控制单体 Composable 规模与重组边界的规范（`ImagePreviewScreen.kt` 已 1064 行） |
| 4 | **滚轮行为单选（`ZOOM` 默认 / `PAGE`），且单图与多图保持完全一致、不做区分**；选 `PAGE` 时无论是否放大，普通滚轮一律翻页（切页自动重置缩放），`Cmd/Ctrl + 滚轮` 缩放当前图片 | 彻底消除「单图 vs 多图行为跳变」及「放大 1.05x 后滚轮突然失灵」的心智割裂；默认 `ZOOM` 兼容老用户习惯 |
| 5 | **点击翻页模式为 `OFF`（默认）/ `EDGE_TAP` / `MOUSE_BUTTONS`（仅桌面），方向固定不反转**（左键或右边缘下一页、右键或左边缘上一页），不随漫画 RTL / 界面 RTL 自动翻转；桌面端额外固定支持鼠标前进/后退侧键 | 既覆盖用户「鼠标左右键」两类理解，又不破坏触屏、漫画气泡点按或详情页右键菜单，且跨作品保持一致手感 |
| 6 | **左右翻页箭头按钮仅限桌面端**（默认开启，移动端不显示按钮也不在设置页展示该开关） | 移动端以触屏手势滑动为主，不额外遮挡画面，也让移动端设置页更简洁 |
| 7 | **新增独立配置 `BrowsingSettings.fullscreenImageQuality = ORIGINAL`（归属 `DevicePreference` 设备级），全屏顶栏只保留唯一一个三档画质切换菜单（中等 / 高 / 原图），页内切换仅对本次预览生效** | 避免顶栏同时堆叠「一键原图」与「画质菜单」两套入口；默认原图零破坏兼容现状，临时切换不污染用户全局默认画质 |
| 8 | **全屏显示 URL 与漫画翻译/原图 URL 严格分离**，通过可选 `qualityVariants` 传递各页多档 URL 并在 `SavedState` 超 32K 字符时优先剥离 | `MangaTranslationCoordinator` 与 `MangaImageBaker` 依赖原图 `imageRevision` 做缓存键、估算和原分辨率导出；分离后无论全屏页内切到哪一档画质，翻译缓存与导出 100% 互通且不撑爆导航快照 |

---

## 2. 现状（已核实）

### 2.1 全应用桌面快捷键与键鼠交互现状

| 作用域 | 当前按键 / 键鼠操作 | 当前实现与问题 | 代码位置 |
|---|---|---|---|
| 全局窗口（`onPreviewKeyEvent`） | `Cmd`(macOS) / `Ctrl`(Win/Linux) + `=` / `+` / `-` / `0`（含小键盘） | `KeyDown`，严格区分平台主修饰键并排除无关修饰键，控制全局 UI 缩放 | `desktopApp/.../DesktopUiScale.kt:97-151`、`desktopApp/.../main.kt:84-91` |
| 全局导航（`EscBackHandler`） | `Esc` | `KeyUp`，**未校验修饰键** | `common/ui/.../KeyEventListener.kt:71-83` |
| 12 个列表/网格页 | `↑` / `↓`、`PageUp` / `PageDown` / `Space` | `KeyDown`，**未校验修饰键**（带 `Cmd/Ctrl/Alt` 也会滚动） | `common/ui/.../KeyEventListener.kt:42-67` |
| 带 `BackToTopButton` 的列表页 | `R`（裸键） | `KeyUp`，**未校验修饰键**（`Cmd/Ctrl + R` 等组合也会误触发） | `common/ui/.../BackToTopButton.kt:47-74` |
| 7 个插画列表页（多选激活时） | `Ctrl/Cmd + A`；`Ctrl/Cmd + 左键`；`Shift + 左键` | `Ctrl/Cmd + A` 未区分平台主修饰键且**未排除 `Alt/Shift`** | `common/ui/.../IllustBatchSelectionHost.kt:181-191`、`common/ui/.../IllustItem.kt:280-329` |
| 双栏/三栏分隔条（聚焦） | `←` / `→` / `Home` / `End` / `Enter` | 组件级 `onKeyEvent`（`KeyDown`） | `common/ui/.../ResizableSplitLayout.kt:338-361` |
| 作品详情页（单/双/三栏） | 右键点图弹菜单（下载 / 另存为 / 复制链接）；无页面级快捷键 | 与全屏预览分属不同页面，互不冲突 | `feature/picture/.../PictureScreen.kt:954-964` |
| 全屏图片预览页 | 仅全局 `Esc`；滚轮强制缩放；左键双击缩放/拖拽平移或横滑翻页 | 缺翻页快捷键、图片缩放快捷键、桌面左右箭头、可选滚轮/点击翻页与画质切换 | `feature/image-preview/.../ImagePreviewScreen.kt` |

- 全局 `LocalKeyEventFlow` 注入位置：`desktopApp/.../main.kt:73-77`、`app/.../MainActivity.kt:50,104-112`、`composeApp/.../MainViewController.kt:61`；但 `CompositionLocal.kt:18-20` 当前在未提供时直接抛 `IllegalStateException`。
- `PicturePreviewInteractionTest.kt:273` 与 `TaoImagePreviewSmokeTest.kt:151` 在**不初始化 MMKV / Koin 且未提供 `LocalKeyEventFlow`** 的独立测试环境中直接挂载单图 `ImagePreviewScreen`，改动必须保持零退化。

### 2.2 全屏预览页、浏览设置与漫画翻译现状

- **全屏预览模块**：`feature/image-preview/src/commonMain/kotlin/com/mrl/pixiv/image/preview/ImagePreviewScreen.kt`（1064 行）：
  - `PlainImagePreviewContent`（`:178-235`）：`CoilZoomAsyncImage`（`:199`）未显式创建 `rememberCoilZoomState()`，外层无法读取缩放态或修改 `disabledGestureTypes`。
  - `ArtworkMangaImagePreview`（`:238-838`）+ `MangaPreviewPageItem`（`:981-1064`，于 `:1006` 创建了 `rememberCoilZoomState()`）。
  - `ImagePreviewTopBar`（`:933-975`）：仅消费 `WindowInsets.statusBars`（尚未对齐 `ArtworkTopBar.kt:55-59` 的横向 `displayCutout` 避让）。
  - `zoomimage-compose:1.7.0`：`ZoomImage.kt:108` 默认挂载 `Modifier.mouseZoom(zoomState.zoomable)`；`MouseZoom.kt:35-41` 检查 `zoomable.disabledGestureTypes and GestureType.MOUSE_WHEEL_SCALE == 0`，`:73-96` 监听 `PointerEventType.Scroll` 并调用 `zoomable.scale(...)`；`ZoomableState.disabledGestureTypes` 为只读属性（`ZoomableState.kt:249`），须通过 `zoomable.setDisabledGestureTypes(...)`（`:556`）设置；缩放倍率通过 `zoomable.userTransform.scaleX` / `zoomable.transform.scaleX` 与 `zoomable.minScale`（`:276-296`）判断。
  - `feature/image-preview/build.gradle.kts` 目前仅有 `commonMain` 与 `androidMain`，尚未配置 `jvmTest` 依赖块。
- **配置与设置页**：
  - `BrowsingSettings.kt`（89 行，归属 `DevicePreference.kt:32`）已包含 `previewImageQuality`、`autoHidePreviewControls`、`tapImageToOpenFullResolutionPreview`、小说标签过滤字段、`searchResultIllustLayout`，以及 `develop`（`937406c2c`）新增的 `pictureDetailLayout`、`pictureThreePaneLeftFraction`、`pictureThreePaneRightFraction` 与 `normalized()`（由 `SettingRepository.setBrowsingSettings` 在 `SettingRepository.kt:238` 调用）。
  - `BrowsingSettingScreen.kt:159-211` 的 `settings_section_image_preview` 分组目前依次有 4 项：「作品详情宽屏布局」「预览图片质量」「自动隐藏预览控件」「点击打开全分辨率预览」；`AiTranslationSettingScreen.kt:377-384` 复用 `RStrings.preview_image_quality`。
  - `SettingChoiceGroupRow`（`SettingGroup.kt:132`）与 `SettingChoiceRow`（`SettingRows.kt:129`）暂不带 `enabled` 参数；`BrowsingSettingScreen.kt:222` 对父开关控制的子项采用条件展开（`if (browsingSettings.filterLongNovelTags)`），且 `SettingGroup.kt:85` 规范建议较长选项使用 `SettingChoiceRow` 分组菜单。
- **详情页入口、路由与漫画翻译耦合**：
  - `PictureScreen.kt` 支持 `SINGLE` / `TWO_PANE` / `THREE_PANE`（`PictureThreePaneContent.kt` + `PictureScrollSyncEffect`），三者共用 `illustImageItems()`（`:502-578`）、`PictureIllustPageItem`（`:1192-1324`）与 `openOriginalPreview`（`:429-450`）；详情页渲染走 `illust.previewImageUrl(index, browsingSettings.previewImageQuality)`（`:525`），进全屏时硬编码 `illust.originalImageUrl(pageIdx)`（`:436-439`）。
  - 其余调用 `navigateToImagePreviewScreen` 的单图入口：`ProfileDetailScreen.kt:132` 与 `NovelScreen.kt:875`。
  - 路由与持久化：`Navigation.kt:55-60, 268-276`、`NavigationManager.kt:198-212`、`Navigation3MainGraph.kt:275-294`、`NavigationRecord.kt:37-76`（`encodeNavigationStateForPersistence` 超 32K 字符时第 2 步先剥离 `Destination.Picture.cover`）。
  - 漫画翻译耦合：`ImagePreviewScreen.kt:271-273` 直接拿 `imageUrls` 构造 `pageUrlsByIndex`，传入 `preloadCachedPages`（`:313`）、`prefetchNextPages`（`:334`）、`estimatePrefetchPlan`（`:360`）、`translatePage`（`:427`）、`bakePageToPng`（`:472`）、`estimateFullMangaPlan`（`:523`）、`startFullMangaTranslation`（`:806`）与 `canExportTranslatedPng`（`:785`）；而 `PictureMangaTranslation.kt:181-214, 254-279, 354-386`、`MangaPageImageLoader.kt:40-82`、`MangaTranslationCoordinator.kt:379, 507, 792, 936` 已原生支持「原图 `imageUrl` + 预览 `fallbackCacheUrl` / `fallbackCacheUrls`」双 URL 机制。

---

## 3. 设计

### 3.1 全局桌面快捷键统一规范（独立前置提交）

先通过一个独立提交统一底层快捷键守卫与分发口径，不混入全屏看图业务代码：

1. **统一修饰键辅助函数**（置于 `common/ui/.../KeyEventListener.kt` 或同包 `ShortcutModifiers.kt`）：
   - `KeyEvent.isPrimaryModifierOnly(isMacOs: Boolean = platform == Platform.Desktop.MacOS, allowShift: Boolean = false)`：macOS 仅 `Meta`、Win/Linux 仅 `Ctrl`，排除另一主修饰键与 `Alt`（按需排除 `Shift`）；
   - `KeyEvent.hasNoCommandModifiers(allowShift: Boolean = false)`：排除 `Ctrl` / `Meta` / `Alt`（默认同时排除 `Shift`；允许 `Shift` 用于输入 `+` 等符号键）；
   - `PointerKeyboardModifiers.isPrimaryModifierOnly(isMacOs: Boolean = platform == Platform.Desktop.MacOS)`：供全屏 `Cmd/Ctrl + 滚轮` 缩放与平台一致的鼠标修饰键判定复用。
2. **收口现有监听点**：
   - `DesktopUiScale.kt`：保持 macOS `Cmd` / Win·Linux `Ctrl` + `=`/`+`/`-`/`0` 行为不变，与公共口径一致；
   - `KeyEventListener.kt`：
     - `keyboardScrollerController`（`↑` / `↓` / `PageUp` / `PageDown` / `Space`）增加 `hasNoCommandModifiers()` 守卫；
     - `EscBackHandler`（`Esc`，保持 `KeyUp` 防长按连退）增加 `hasNoCommandModifiers()` 守卫；
   - `BackToTopButton.kt`：裸 `R` 键保持原回顶/刷新逻辑与 `KeyUp`，增加 `hasNoCommandModifiers()` 守卫（不再误吃 `Cmd/Ctrl + R`、`Alt + R`）；
   - `IllustBatchSelectionHost.kt`：`Cmd/Ctrl + A` 改用 `isPrimaryModifierOnly()`，排除 `Alt`/`Shift` 并按平台区分主修饰键；
   - `CompositionLocal.kt`：`LocalKeyEventFlow` 默认值改为只读空 `SharedFlow`（`MutableSharedFlow<KeyEvent>().asSharedFlow()`），保证独立 UI 测试（如 `PicturePreviewInteractionTest`、`TaoImagePreviewSmokeTest`）与 Compose 预览无需强制注入也能安全挂载 `KeyEventListener`。

#### 修改后的全应用桌面快捷键总表

| 层级 | 按键 / 鼠标 | 行为 | 修饰键与约束 |
|---|---|---|---|
| **全局** | `Cmd`(macOS) / `Ctrl`(Win/Linux) + `=` / `+` / `-` / `0`（含小键盘） | 放大 / 缩小 / 重置**应用 UI 缩放** | 顶层 `onPreviewKeyEvent`，严格主修饰键，全应用统一 |
| **全局** | `Esc` | 依次关闭当前浮层（画质菜单 / 选项面板 / 译文列表 / 弹窗）→ 退出多选 → 退出全屏 / 返回上一页 | `KeyUp` + 无修饰键守卫 |
| **列表页** | `↑` / `↓` / `PageUp` / `PageDown` / `Space` | 滚动列表 / 翻屏 | `KeyDown` + 无修饰键守卫 |
| **列表页** | `R` | 已滚动回顶 / 顶部刷新 | `KeyUp` + 无修饰键守卫 |
| **列表多选** | `Cmd/Ctrl + A`；`Cmd/Ctrl + 左键`；`Shift + 左键` | 全选 / 进多选 / 范围连选 | 平台主修饰键守卫 |
| **分栏条（聚焦）** | `←` / `→` / `Home` / `End` / `Enter` | 调宽 / 贴边 / 复位 | 组件聚焦态 `KeyDown` |
| **全屏看图（键盘，翻页）** | `←` / `→`、`PageUp` / `PageDown`、`Home` / `End` | 上一页 / 下一页 / 第一页 / 最后一页（固定物理方向，不随漫画 RTL 反转） | `KeyDown` + 无修饰键；浮层打开时暂停 |
| **全屏看图（键盘，缩放）** | `=`（`+`）/ `-` / `0`（含小键盘） | 放大 / 缩小 / 重置**当前图片缩放** | `KeyDown` + 无 `Ctrl/Cmd/Alt`（`=`/`+` 允许 `Shift`）；与全局 UI 缩放清晰分层 |
| **全屏看图（鼠标固定）** | 左键双击 / 拖拽；鼠标后退 / 前进侧键 | 切换缩放 / 平移；上一页 / 下一页 | 侧键走 `event.buttons.isBackPressed` / `isForwardPressed` |
| **全屏看图（鼠标滚轮，可配）** | `ZOOM`（默认）：普通滚轮缩放<br>`PAGE`：普通滚轮一律翻页（切页重置缩放），`Cmd/Ctrl + 滚轮` 缩放当前图片 | **单图与多图行为完全一致，不做区分**；`PAGE` 模式下无论是否放大普通滚轮均走翻页逻辑 | 仅桌面端可配 |
| **全屏看图（鼠标点击，可配）** | `OFF`（默认）<br>`EDGE_TAP`（左 25% 上页 / 中 50% 显隐控件 / 右 25% 下页）<br>`MOUSE_BUTTONS`（仅桌面：左键下页 / 右键上页） | 方向固定不反转；左键/边缘翻页在**放大态暂停**且**漫画译文气泡优先**；右键仅全屏生效，不与详情页右键菜单冲突 | 移动端仅提供 `OFF` / `EDGE_TAP` |
| **全屏看图（左右箭头）** | 桌面端多图默认显示左右翻页箭头按钮（设置页可关） | 点击切上一页 / 下一页 | **仅桌面端**（移动端不提供） |

---

### 3.2 配置模型与设置页

在 `BrowsingSettings.kt` 末尾追加以下枚举与字段（全部带默认值，确保旧 JSON 与 `normalized()` 零破坏兼容）：

```kotlin
@Serializable
enum class FullscreenWheelAction {
    ZOOM, // 滚轮缩放（保持现有默认行为）
    PAGE, // 滚轮翻页（按住 Cmd/Ctrl + 滚轮缩放）
}

@Serializable
enum class FullscreenClickPagingMode {
    OFF,           // 关闭点击翻页
    EDGE_TAP,      // 点击画面左右边缘翻页
    MOUSE_BUTTONS, // 鼠标左键下一页、右键上一页（仅桌面端生效）
}
```

```kotlin
@Serializable
data class BrowsingSettings(
    val previewImageQuality: PreviewImageQuality = PreviewImageQuality.MEDIUM,
    val autoHidePreviewControls: Boolean = true,
    val tapImageToOpenFullResolutionPreview: Boolean = true,
    val filterLongNovelTags: Boolean = false,
    val maxNovelTagLength: Int = DEFAULT_MAX_NOVEL_TAG_LENGTH,
    val maxNovelTagSegments: Int = DEFAULT_MAX_NOVEL_TAG_SEGMENTS,
    val searchResultIllustLayout: SearchResultIllustLayout = SearchResultIllustLayout.SQUARE,
    val pictureDetailLayout: PictureDetailLayout = PictureDetailLayout.TWO_PANE,
    val pictureThreePaneLeftFraction: Float = DEFAULT_THREE_PANE_LEFT_FRACTION,
    val pictureThreePaneRightFraction: Float = DEFAULT_THREE_PANE_RIGHT_FRACTION,
    val fullscreenImageQuality: PreviewImageQuality = PreviewImageQuality.ORIGINAL,
    val fullscreenShowArrowButtons: Boolean = true,
    val fullscreenWheelAction: FullscreenWheelAction = FullscreenWheelAction.ZOOM,
    val fullscreenClickPagingMode: FullscreenClickPagingMode = FullscreenClickPagingMode.OFF,
)
```

> 平台生效规则：
> - `BrowsingSettings` 归属 `DevicePreference`，按设备独立保存；若跨平台导入备份（`SettingRepository.restore`），移动端自动忽略桌面专属项：不渲染左右箭头、不禁用滚轮缩放、`MOUSE_BUTTONS` 按 `OFF` 处理。

在 `BrowsingSettingScreen.kt` 中拆分为两个职责清晰的 `SettingGroup`（复用同文件 `filterLongNovelTags` 的条件展开模式，无需改造 `SettingChoiceGroupRow` / `SettingChoiceRow` 的禁用态）：

1. **`settings_section_image_preview`（图片预览 — 作品详情侧，3 项）**：
   - **作品详情宽屏布局**（已有，`pictureDetailLayout`：双栏 / 三栏；同步改为带 `supportingText` 的 `SettingChoiceRow`，同页「作品展示列数（竖屏/横屏）」也一并收口为 `SettingChoiceRow`，使浏览设置页仅保留「预览图片质量」1 处相连按钮组焦点）
   - **详情页预览画质**（原 `preview_image_quality`：中等 / 高 / 原图；调整文案时同步核对 `AiTranslationSettingScreen.kt:377` 复用处的语境）
   - **自动隐藏预览控件**（已有，`autoHidePreviewControls`，仅作用于作品详情页）
2. **新增分组「全屏预览」（`settings_section_fullscreen_preview`）**：
   - **点击图片打开全屏预览**（开关 `tapImageToOpenFullResolutionPreview`，文案微调不再硬写死「原图」）
   - 以下子项在 `if (browsingSettings.tapImageToOpenFullResolutionPreview)` 时展开（全屏分组不使用相连按钮组，统一采用 `SettingSwitchRow` 与带 `supportingText` 的 `SettingChoiceRow`，避免同页按钮组过度堆叠与窄屏/多语截断）：
     - **全屏预览画质**（`fullscreenImageQuality`，`SettingChoiceRow` + `supportingText`：中等 / 高 / 原图，默认原图）
     - **显示左右翻页按钮**（**仅桌面端展示**，`fullscreenShowArrowButtons`，`SettingSwitchRow`，默认开启）
     - **点击翻页**（移动端：`SettingSwitchRow`「点击画面边缘翻页」，切换 `EDGE_TAP` / `OFF`；桌面端：`SettingChoiceRow`「点击翻页方式」+ `supportingText`，下拉选项为 `关闭 / 画面边缘 / 鼠标左右键`）
     - **鼠标滚轮行为**（**仅桌面端展示**，`fullscreenWheelAction`，`SettingChoiceRow` + `supportingText`：缩放图片 / 切换上下页，副标题说明按住 `Cmd/Ctrl + 滚轮` 缩放当前图片）

---

### 3.3 全屏翻页与交互宿主 `ImagePreviewPagerHost`

#### 入口解耦与文件拆分

- **设置注入与测试隔离**：`ImagePreviewScreen` 新增可选参数 `browsingSettings: BrowsingSettings = BrowsingSettings()`、`qualityVariants: List<ImagePreviewPageQualityUrls> = emptyList()`、`initialPlaceholderUrl: String? = null`。生产入口 `Navigation3MainGraph.kt:286` 通过 `requireUserPreferenceFlow.collectAsStateWithLifecycle { browsingSettings }` 传入实时配置；`PicturePreviewInteractionTest` 与 `TaoImagePreviewSmokeTest` 继续零依赖调用，不初始化 MMKV/Koin。
- **独立文件 `feature/image-preview/.../ImagePreviewPagerHost.kt`**：包裹 `HorizontalPager`，统一服务 `PlainImagePreviewContent` 与 `ArtworkMangaImagePreview`。
- **每页缩放状态托管**：在 `HorizontalPager` 每页内创建 `zoomState = rememberCoilZoomState()` 并注册到 `pageZoomStates` 映射表，通过 `pageContent: @Composable (page: Int, zoomState: CoilZoomState, onCanvasTap: (Offset) -> Unit) -> Unit` 向下分发：
  - `disableDefaultWheelScale = platform.isDesktop() && browsingSettings.fullscreenWheelAction == FullscreenWheelAction.PAGE`（**不按 `pageCount` 区分，单图与多图完全一致**），通过 `LaunchedEffect(disableDefaultWheelScale)` 调用 `zoomState.zoomable.setDisabledGestureTypes(...)`；
  - 通过 `LaunchedEffect(pagerState.settledPage)` 在页面离开可见态后调用 `zoomState.zoomable.reset()`，避免切回旧页停留在放大位置；
  - `ImagePreviewPagerHost` 通过 `currentZoomState = pageZoomStates[pagerState.currentPage]` 统一执行键盘缩放、`Cmd/Ctrl + 滚轮` 缩放与点击翻页的放大态判定。

```kotlin
internal fun interface PageNavigator {
    fun moveBy(delta: Int): Boolean // -1 上一页，+1 下一页；单图或到达首尾返回 false
    fun moveTo(targetPage: Int): Boolean // Home / End 跳首尾页
}
```

翻页动作统一执行：目标页做 `coerceIn(0, pageCount - 1)`，无变化返回 `false`；协程内调用 `pagerState.animateScrollToPage(target)`（连续快速按键/滚轮时取消上一次动画或切 `scrollToPage`，避免排队卡顿）。全屏控件显隐维护在局部状态 `showControls`（默认 `true`，独立于详情页 `autoHidePreviewControls`），当画质菜单、漫画选项面板、译文底表或确认弹窗打开、或正在翻译/批量翻译时保持可见且暂停画布翻页快捷键。

#### 1) 左右翻页箭头按钮（仅桌面端）

- 条件：`platform.isDesktop() && pageCount > 1 && browsingSettings.fullscreenShowArrowButtons`（移动端永不渲染）。
- 位置：置于画布 `Box` 内（漫画全屏宽屏展开右侧译文侧栏时位于 `Row` 的 `weight(1f)` 内部，自然避开侧栏），对齐 `Alignment.CenterStart` / `Alignment.CenterEnd`，内缩 `16.dp` 并避开顶部栏与底部批量翻译进度条；同时给 `ImagePreviewTopBar` 补齐横向 `WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)` 避让（对齐 `ArtworkTopBar.kt`）。
- 样式：复用 `ImagePreviewTopBar` 同款中性底色 `FilledTonalIconButton`（`surfaceContainerHigh` + `onSurfaceVariant`，`CircleShape`），图标 `ChevronLeft` / `ChevronRight`；首页隐藏左按钮，末页隐藏右按钮。
- 悬停优化：指针静止 2~3 秒后柔和淡出、鼠标移动立即显现，减少画面遮挡。

#### 2) 鼠标滚轮行为（桌面端，单图与多图一致）

- **`FullscreenWheelAction.ZOOM`（默认）**：保留 `ZoomImage` 内置 `MouseZoomNode`，单图与多图均由无修饰键滚轮缩放图片。
- **`FullscreenWheelAction.PAGE`**：
  - 无论单图还是多图，均给 `zoomState.zoomable` 调用 `setDisabledGestureTypes(GestureType.MOUSE_WHEEL_SCALE)`；
  - 在 `ImagePreviewPagerHost` 外层监听 `PointerEventType.Scroll`（浮层打开时跳过）：
    - 按住平台主修饰键（`event.keyboardModifiers.isPrimaryModifierOnly()`，macOS `Cmd` / Win·Linux `Ctrl`）：沿用 `MouseZoom.kt:83-94` 逻辑，经 `zoomable.mouseWheelScaleCalculator` + `touchPointToContentPointF(pointerPosition)` 调用 `zoomable.scale(targetScale = ..., animated = false, centroidContentPointF = ...)` 缩放当前图片（单图与多图体验一致）；
    - 未按修饰键：**无论当前图片是否放大、无论单图还是多图**，统一进入翻页分支——向下滚（`deltaY > 0`）调 `moveBy(+1)`，向上滚（`deltaY < 0`）调 `moveBy(-1)`（单图返回 `false` 不产生意外缩放；多图切页后旧页自动 `reset()`）；
    - 加上 **180ms 节流 + 累计滚动阈值**，防止 macOS 触控板惯性或无阻尼滚轮一次跳过多页。

#### 3) 鼠标点击与侧键翻页

- **`EDGE_TAP`（三端可选）**：
  - 画布水平划分为 `左 25%`（上一页） / `中 50%`（切换控件显隐） / `右 25%`（下一页），方向固定不反转。
  - 通过 `CoilZoomAsyncImage(onTap = ...)` 接入，保留双击放大消歧；漫画页在 `MangaPreviewPageItem` 中先调 `findTappedMangaBlockId(...)`，命中译文气泡时优先偷看原文，未命中再交给 `onCanvasTap`。
  - 放大态（`zoomable.userTransform.scaleX > 1.02f`）禁用边缘点击翻页；单图时左/右边缘无翻页动作（可仅保留显隐控件）。
- **`MOUSE_BUTTONS`（仅桌面端生效）**：
  - 左键单击（走 `onTap`，天然避开左键拖拽与双击放大）：未放大且未命中漫画气泡时调 `moveBy(+1)`（下一页）；
  - 右键单击（`PointerEventType.Press` 记录 `event.buttons.isSecondaryPressed` 与按压坐标，松开时确认位移小于拖移阈值后触发，避免拖拽误触）：调 `moveBy(-1)`（上一页）并消费事件；方向固定不反转。
  - 顶栏、画质菜单、左右箭头、译文侧栏与弹窗均在画布上层，点击不会误触发翻页。
- **鼠标侧键（仅桌面端固定支持）**：通过 `commonMain` 通用 API 监听 `event.buttons.isBackPressed`（上一页）与 `event.buttons.isForwardPressed`（下一页）。

#### 4) 键盘翻页与图片缩放（全屏页默认启用）

在 `ImagePreviewPagerHost` 中统一挂载 `KeyEventListener`（因 `LocalKeyEventFlow` 已改为空流默认，单图与无注入测试均可安全挂载），仅响应 `KeyEventType.KeyDown` 且在无浮层打开时生效：

- **翻页**（`hasNoCommandModifiers()`）：
  - `Key.DirectionLeft` / `Key.PageUp` → `moveBy(-1)`；
  - `Key.DirectionRight` / `Key.PageDown` → `moveBy(+1)`；
  - `Key.MoveHome` → `moveTo(0)`；
  - `Key.MoveEnd` → `moveTo(pageCount - 1)`。
- **当前图片缩放 / 复位**（不带 `Ctrl`/`Cmd`/`Alt`，与全局 UI 缩放彻底隔离）：
  - `Key.Equals` / `Key.Plus` / `Key.NumPadAdd`（允许 `Shift`）→ 对当前页 `zoomState.zoomable.scaleBy(1.25f, animated = true)`；
  - `Key.Minus` / `Key.NumPadSubtract`（非 `Shift`）→ `zoomState.zoomable.scaleBy(0.8f, animated = true)`；
  - `Key.Zero` / `Key.NumPad0`（非 `Shift`）→ `zoomState.zoomable.reset()`。
- **退出**：画质下拉菜单 / 底部表单 / 确认弹窗打开时，优先消费 `Esc` 关闭浮层；无浮层时由全局 `EscBackHandler` 退出全屏页。

---

### 3.4 全屏分辨率选项、顶栏唯一画质菜单与漫画翻译兼容

#### 路由与数据传递

由于全屏顶栏需要直接支持三档画质（`中等` / `高` / `原图`）自由切换（含从默认「原图」降到「高」或「中等」），路由需携带每页可用的多档 URL 候选，同时确保 `SavedState` 体积安全：

```kotlin
@Serializable
@Immutable
data class ImagePreviewPageQualityUrls(
    val medium: String = "",
    val high: String = "",
    val original: String = "",
) {
    fun urlFor(quality: PreviewImageQuality, fallback: String): String = when (quality) {
        PreviewImageQuality.MEDIUM -> listOf(medium, high, original, fallback)
        PreviewImageQuality.HIGH -> listOf(high, medium, original, fallback)
        PreviewImageQuality.ORIGINAL -> listOf(original, high, medium, fallback)
    }.firstOrNull { it.isNotBlank() } ?: fallback

    fun hasMultipleQualities(): Boolean =
        setOf(medium, high, original).count { it.isNotBlank() } > 1
}
```

- **路由扩展**（`Navigation.kt:55-60` 末尾追加可选字段，同步透传至 `NavigationManager.navigateToImagePreviewScreen` 与 `Navigation3MainGraph.kt:275-294`，单图老调用方零改动）：
  ```kotlin
  @Serializable
  data class ImagePreview(
      val imageUrls: List<String>,
      val initialIndex: Int,
      val sharedImage: PictureImageKey? = null,
      val context: ImagePreviewContext? = null,
      val qualityVariants: List<ImagePreviewPageQualityUrls> = emptyList(),
      val initialPlaceholderUrl: String? = null,
  ) : Destination()
  ```
- **持久化超限安全裁剪**（`NavigationRecord.kt:37-76`）：
  - 在 `encodeNavigationStateForPersistence` 第 2 步剥离 `Destination.Picture.cover` 的同时，一并剥离 `Destination.ImagePreview` 的 `qualityVariants`（置 `emptyList()`）与 `initialPlaceholderUrl`（置 `null`）；
  - 常规多页作品（数十页内）可完整持久化并在进程重建后恢复；超长漫画超过 32K 字符预算时优先剥离候选变体，保住 `imageUrls` 与导航栈不溢出。
- **详情页调用点**（`PictureScreen.kt:429-450`，单栏 / 双栏 / 三栏共用）：
  - 原 `openOriginalPreview` 改名为 `openImagePreview`；
  - 逐页收集 `pageIdx`、`displayUrl = illust.previewImageUrl(pageIdx, browsingSettings.fullscreenImageQuality)` 及 `ImagePreviewPageQualityUrls(medium, high, original)`；
  - 过滤有效页后按 **`pageIdx == index`** 计算 `initialIndex`（避免 `indexOf(url)` 在回退 URL 重复时定位错页）；
  - 仅在任意页 `hasMultipleQualities()` 时传入 `qualityVariants`；仅在当前页详情预览 URL `detailUrl` 与 `imageUrls[initialIndex]` 不同时传入 `initialPlaceholderUrl`。

#### 顶栏唯一「画质切换菜单」（仅本次预览生效）

- 在 `ImagePreviewScreen` 维护会话级状态 `var sessionQuality by rememberSaveable { mutableStateOf(browsingSettings.fullscreenImageQuality) }`（切换仅作用于当前全屏预览，**不写回 `BrowsingSettings.fullscreenImageQuality`**）。
- 每页有效显示 URL：`qualityVariants.getOrNull(page)?.urlFor(sessionQuality, fallback = imageUrls[page]) ?: imageUrls[page]`。
- 记录每页上一次已加载的显示 URL（`lastDisplayUrlByPage`），构建 `ImageRequest` 时：
  - 首帧且未切换过画质：使用 `placeholderMemoryCacheKey(initialPlaceholderUrl)`，消除详情页 → 全屏页转场黑屏；
  - 页内切换画质后：使用 `placeholderMemoryCacheKey(previousUrl)`，保证「中等 ↔ 高 ↔ 原图」原地切换期间保留已渲染画面、**零黑屏闪烁**。
- **UI 控件**：
  - 顶栏右侧**只保留唯一一个画质切换入口**（漫画全屏放在 `ImagePreviewMangaActions` 左侧，普通预览放在顶栏最右侧），仅在 `qualityVariants` 非空且当前作品存在多档不同 URL 时显示；
  - 使用中性底色胶囊按钮或图标按钮（展示当前档位短标签如「原图」/「高」/「中等」，或高清图标 + 展开指示），点击弹出 M3 Expressive `DropdownMenuPopup` + `DropdownMenuGroup` + `SelectableDropdownMenuItem`（与 `SettingChoiceRow` 同款选中对勾样式），支持直接切换 `中等` / `高` / `原图`（仅列出该页/作品实际可用的档位，若高与原图相同不重复混淆）。

#### 漫画翻译与烘焙导出解耦

- 在 `ArtworkMangaImagePreview` 中分离两份映射：
  - `canonicalOriginalUrlsByIndex`：优先取 `qualityVariants.getOrNull(pos)?.original?.takeIf { it.isNotBlank() }`，为空时回退 `imageUrls[pos]`；
  - `displayUrlsByIndex`：取当前 `sessionQuality` 对应的每页有效显示 URL。
- 全部涉及缓存键、估算、翻译与原分辨率导出的调用统一使用 `canonicalOriginalUrlsByIndex`：
  - `coordinator.preloadCachedPages`（`:313`）、`coordinator.estimatePrefetchPlan`（`:360`）、`coordinator.estimateFullMangaPlan`（`:523`）、`mangaImageBaker.bakePageToPng`（`:472`）及 `canExportTranslatedPng`（`:785`）；
  - `coordinator.translatePage`（`:427`）、`coordinator.prefetchNextPages`（`:334`）、`coordinator.startFullMangaTranslation`（`:806`）：`imageUrl` / `pageImageUrls` 始终传 `canonicalOriginalUrlsByIndex`；当 `!mangaSettings.detailUseOriginalImage` 时传入 `displayUrlsByIndex` 作为 `fallbackCacheUrl` / `fallbackCacheUrls`（相同 URL 会被 `MangaPageImageLoader.kt:67` 自动忽略，与 `PictureMangaTranslation.kt` 完全一致）。
- 无论全屏页内将显示画质切到哪一档，详情页（单/双/三栏）与全屏页之间的漫画译文缓存、预译估算和原分辨率 PNG 导出均 100% 互通。

---

### 3.5 多语言资源同步

- 新增设置项标题、选项文案、说明文案与无障碍标签（全屏预览分组名、全屏预览画质、显示左右翻页按钮、点击翻页方式、鼠标滚轮行为、上一张、下一张、切换画质等）收拢至独立 XML（如 `fullscreen_preview.xml`，对齐 `picture_detail_layout.xml` 与 `batch_download.xml`），同步补齐全部 13 种语言；
- 若修改现有 `preview_image_quality`、`tap_image_to_open_full_resolution_preview` 及说明原文，须逐一审核全部 13 种语言并核对 `AiTranslationSettingScreen.kt:377` 复用处语义；
- 完成后运行 `python3 scripts/check_localizations.py`。

---

## 4. 实施阶段与提交拆分

| 阶段 | 提交拆分 | 内容 | 依赖 | 说明 |
|---|---|---|---|---|
| **0** | **独立提交 1** | 全局桌面快捷键统一：平台主修饰键与无修饰键守卫工具函数、`KeyEventListener` / `EscBackHandler` / `BackToTopButton` / `IllustBatchSelectionHost` 守卫收口、`LocalKeyEventFlow` 空流默认与对应单测 | 无 | 先清理底层快捷键卫生，变更边界纯粹 |
| **1** | 提交 2（或与 2/3/4 合并为功能提交） | `BrowsingSettings` 新字段、`BrowsingSettingScreen`「全屏预览」分组（按桌面/移动区分显隐）与 13 语资源同步 | 0 | 数据与设置层先行，兼容现有三栏设置与 `normalized()` |
| **2** | 同上 | `ImagePreviewPagerHost.kt`：桌面左右箭头、键盘翻页与无修饰键 `=`/`+`/`-`/`0` 控图缩放、单/多图一致的滚轮 `ZOOM`/`PAGE`（含 `Cmd/Ctrl + 滚轮` 缩放）、边缘点击与鼠标左右键/侧键翻页、浮层优先拦截 | 0、1 | 普通预览与漫画预览共用 |
| **3** | 同上 | 全屏分辨率选择：`ImagePreviewPageQualityUrls`、`Destination.ImagePreview`、`NavigationManager`、`Navigation3MainGraph`、`NavigationRecord` 32K 裁剪、`PictureScreen` 入口、顶栏唯一三档画质菜单（仅本次预览生效）、漫画翻译原图修订保持 | 1 | 保证单/双/三栏兼容、零黑屏切画质与漫画缓存互通 |
| **4** | 同上 | `feature/image-preview/build.gradle.kts` 补齐 `jvmTest` 依赖、核心单测/UI 测试、临时 Preview 视觉审核与跨端回归 | 2、3 | 覆盖三栏往返与单图无 MMKV 烟测 |

---

## 5. 回归与验证

- **构建与检查**：
  - `./gradlew :common:data:jvmTest :common:core:jvmTest :common:ui:jvmTest :feature:image-preview:jvmTest :feature:picture:jvmTest :composeApp:jvmTest -PcomposePreview=true`
  - `./gradlew :app:assembleDebug`、`:app:verifyFossDependencies -PapplyFirebasePlugins=false`
  - `python3 scripts/check_localizations.py`
- **关键单元测试与 UI 测试**：
  - **独立提交 1（快捷键守卫）**：
    - `KeyEventListener` / 修饰键守卫单测：验证 `keyboardScrollerController`、`EscBackHandler`、`BackToTopButton`（`R`）忽略带 `Ctrl`/`Cmd`/`Alt` 的组合键；`IllustBatchSelectionHost` 按平台主修饰键响应 `Cmd/Ctrl + A` 并拒绝 `Alt`/`Shift` 组合；未提供 `LocalKeyEventFlow` 时挂载 `KeyEventListener` 不崩溃。
  - **数据与导航序列化**：
    - `BrowsingSettingsSerializationTest`：在现有三栏设置测试基础上补充旧 JSON 默认回退断言（`fullscreenImageQuality = ORIGINAL`、`fullscreenShowArrowButtons = true`、`fullscreenWheelAction = ZOOM`、`fullscreenClickPagingMode = OFF`）与新字段 JSON 往返测试。
    - `NavigationSerializationTest`：`Destination.ImagePreview` 携带与不携带 `qualityVariants` / `initialPlaceholderUrl` 均可正常序列化/反序列化，超 32K 字符时优先剥离 `qualityVariants` / `initialPlaceholderUrl` 且保持可恢复。
  - **全屏翻页、缩放与画质菜单交互测试**（`feature/image-preview/src/jvmTest`，参考 `PicturePreviewInteractionTest.kt` 使用 `runDesktopComposeUiTest`）：
    - 桌面多图预览点击左右箭头正确切页（首页无左箭头、末页无右箭头）；移动端不渲染左右箭头；
    - 键盘 `←`/`→`、`PageUp`/`PageDown`、`Home`/`End` 正确翻页；无修饰键 `=`/`+`/`-`/`0` 正确缩放与复位当前图片；带 `Ctrl`/`Cmd`/`Alt` 或浮层打开时不误触发；
    - `fullscreenWheelAction = PAGE` 时，**单图与多图**均禁用默认滚轮缩放，多图无论是否放大普通滚轮一律翻页且重置离屏页缩放，单图普通滚轮不触发缩放，`Cmd/Ctrl + 滚轮` 正常缩放当前图片；
    - `EDGE_TAP` 模式下左/右 25% 翻页、中 50% 不翻页，放大态不误翻页；
    - `MOUSE_BUTTONS` 模式下左键下页、右键上页，鼠标前进/后退侧键正常切页；
    - 漫画预览下点击译文气泡优先偷看原文，不触发边缘/左键翻页；
    - 顶栏唯一画质菜单可切换 `中等` / `高` / `原图` 且不改写 `BrowsingSettings.fullscreenImageQuality`；
    - 漫画翻译联动：全屏切到 `MEDIUM` 时仍命中详情页已生成的漫画翻译缓存，`imageRevision` 与预译/批量估算不错位；
    - 现有 `PicturePreviewInteractionTest`、`TaoImagePreviewSmokeTest`（无 MMKV/Koin/`LocalKeyEventFlow` 烟测）与 `PictureAdaptiveLayoutTest`（单/双/三栏与 `PictureScrollSyncEffect`）全部通过。
- **跨端人工实测**：
  - Windows / macOS 桌面端：验证全局 `Cmd/Ctrl + =/-/0` UI 缩放与全屏无修饰键 `=/-/0` 图片缩放互不干扰；验证单/多图在 `ZOOM` 与 `PAGE` 滚轮模式下行为一致（含触控板防连跳）；验证详情页双/三栏进出全屏后滚动锚点恢复与详情页右键菜单互不干扰；验证顶栏三档画质切换无黑屏且退出重进恢复默认画质。
  - Android / iOS：确认无左右翻页按钮、设置页隐藏桌面专属项、触屏双指缩放/双击/滑动/横屏挖孔避让/漫画译文气泡与顶栏三档画质菜单均无退化。
