# PiPixiv 设计语言

本规范用于 Android、iOS 和桌面端的新页面设计与现有页面评审。整体遵循标准 Material 3 Expressive，配色沿用现有主题和生成规则，本规范不改任何色值。

视觉稿在 `design/pipixiv-expressive.explore.kt` 的「定稿」方向，包括首页、作品详情（画面与信息区两个状态）和外观设置（页顶与滚到「显示」两个状态）。下文的关键规则都以这几页为例。

外观设置稿照搬现有外观页，只把「显示」下两行开关的底色从作品卡色改为分组色。它是设置类页面的基准：本规范只纠正容器颜色这类明显的问题，不为了统一而替换现有控件。

---

## 1. 设计原则

1. **作品优先。** 插画、漫画和小说正文是每个页面的主角，其他元素都给它让位。
   - 作品详情的画面占满宽度，不加圆角、描边、阴影或渐变，页与页之间无缝。
   - 顶栏和操作条浮在画面上，不操作时自动隐藏。
2. **用色阶分层，不靠到处加卡片。**
   - 页面底色是 `surface`，分组用低一级的 `surfaceContainerLow`。
   - 只有「一件作品」才用 `surfaceContainerHigh` 加轻阴影的卡片。
   - 一个页面里只有需要把作品一个个分开的地方，才出现最深的容器色。
3. **圆角按标准 M3 刻度取值，不刻意放大。**
   - 圆角用来表达「这是一个可点的块或控件」，不是装饰。
   - 列表行、信息分组和作品卡最大 16dp。28dp 只用于 M3 组件自带的对话框、弹层，以及少数整块展示容器（外观页样机卡、我的页身份卡）。
4. **控件按意图区分，不追求统一换新。**
   - 标签和筛选的外形必须能一眼分开。
   - 设置行里的单选沿用弹出菜单。
   - 只有少量需要并排对比的选项，才单独做成 ToggleButton 组（见第 6 节）。
   - 现有页面里用得顺手的控件保留，不批量替换。
5. **Expressive 用在交互和状态上，不用在作品上。**
   - 这些地方可以用：按压和选中时的形变、连接式按钮组、浮动工具栏、弹簧动效、Emphasized 字重。
   - 作品画面不做任何形状遮罩或装饰。
6. **宽屏是展开，不是拉伸。** 窗口变宽时，展示更多列、第二栏或常驻操作，而不是把手机布局横向拉长。
   - 网格和缩略图行按最小尺寸自适应列数，元素在各宽度下大小接近，多出的宽度用来多放内容，不加宽度上限把内容挤在一侧。

---

## 2. 形状与圆角 Token

应用不覆盖 `Shapes`，直接使用 M3 默认刻度。

| Token | 值 | 用在 | 不要用在 |
| --- | --- | --- | --- |
| 无圆角 | 0dp | 详情页作品画面、全屏图片预览、小说阅读正文页 | 任何作品卡 |
| `extraSmall` | 4dp | 分段列表的内侧角（`ListItemDefaults.segmentedShapes` 自带） | 自定义容器 |
| `small` | 8dp | 标签 Tag、设置行弹出菜单的当前值（`DropDownSelector`）、缩略图（作者其他作品、搜索联想图）、封面小图 | 作品卡、分组 |
| `medium` | 12dp | 所有「一件作品」的卡片：瀑布流插画卡、小说卡、漫画章节卡、相关作品；外观页色板的点按范围 | 设置分组、信息分组 |
| `large` | 16dp | 设置行（`SettingRow`，每行独立 16dp）；分段列表的外侧角 | 作品卡 |
| `extraLarge` | 28dp | M3 组件自带的对话框、底部弹层、搜索栏；整块展示容器：外观页样机卡、我的页身份卡 | 设置行、信息分组、作品卡 |
| `full` | 胶囊或圆形 | 按钮、ToggleButton 组两端、FilterChip（现有 `PillFilterChip`）、页码胶囊、作品徽标（页数、AI）、浮动工具栏、液态玻璃悬浮导航栏、头像 | 承载多行文字的容器 |

补充规则：

- **嵌套圆角 = 外圆角 − 内边距。** 作品卡里的图片顶部跟随卡片的 12dp，底部直角，直接接标题区。
- **形变交给组件。** Button、ToggleButton 和 SegmentedListItem 的按压、选中形变用组件的 `shapes` 参数默认值，不要自定义动画。
- **不用 `MaterialShapes` 做作品遮罩。** 异形只可用于空状态插画或成就类装饰。

---

## 3. 字阶

每屏最多五种清晰区分的字阶。强调用 Emphasized 字阶，不要额外加粗或换色。

| 场景 | 字阶 | 颜色 |
| --- | --- | --- |
| 二级页标题 | 现有 `TopAppBar` 自带（`titleLarge`） | `onSurface` |
| 作品详情标题 | `headlineSmallEmphasized` | `onSurface` |
| 区块标题（相关作品、评论） | `titleMediumEmphasized`，加 `heading()` 语义 | `onSurface` |
| 设置分组标题（`SettingSectionTitle`） | `labelLarge`，建议补 `heading()` 语义 | `primary` |
| 作品卡标题 | `titleSmall`，单行省略 | `onSurface` |
| 作品卡作者 | `labelMedium`，单行省略 | `onSurfaceVariant` |
| 列表主文本、辅助文本 | ListItem 默认（`bodyLarge`、`bodyMedium`） | `onSurface`、`onSurfaceVariant` |
| 简介、说明 | `bodyMedium` | `onSurface` |
| 标签 | `labelLarge` | 原名 `primary`，译名 `onSurfaceVariant` |
| 数字（浏览、收藏、日期、ID、页码、评论数） | `labelLarge`、`labelMedium`，等宽数字 | `onSurfaceVariant` |
| 小说正文 | 从 `bodyLarge` 起，由用户调节 | `onSurface` |

数字统一使用等宽数字（现有的 `TextStyle.tabularNumbers`），滚动或刷新时不跳宽。视觉稿用 Google Sans Code 演示这一效果。

---

## 4. 间距

基于 8dp 网格，可用值为 `4 / 8 / 12 / 16 / 24 / 32 / 48`dp。

| 项目 | 窄屏（<600dp） | 600dp 及以上 |
| --- | --- | --- |
| 页面左右边距 | 16dp | 24dp |
| 瀑布流卡片间距（`IllustGridSpacing.cardGap`） | 8dp | 12dp |
| 分段列表项间距 | `ListItemDefaults.SegmentedGap` | 同左 |
| 设置行间距 | 4dp | 同左 |
| 分组与分组之间 | 8–16dp | 16–24dp |
| 区块标题 | 上 16dp，下 4dp | 同左 |
| 设置分组标题 | 左 16dp，上 20dp，下 8dp | 同左 |
| 作品卡标题区内边距 | 左 12dp，右 4dp（留给收藏按钮），上下 4dp | 同左 |
| 内容被浮动工具栏或右下角按钮组遮住的部分 | 列表底部留出它们的高度（详情页浮动工具栏约 104dp） | 同左 |

网格列数（都按最小尺寸自适应，不写死列数）：

| 位置 | 列数规则 | 说明 |
| --- | --- | --- |
| 首页、收藏、搜索结果的瀑布流 | `StaggeredGridCells.Adaptive(150dp)` | 即现有「自动」列数，手机约 2 列 |
| 详情页相关作品 | `Adaptive(150dp)`，与首页相同 | 卡片规则和首页一致 |
| 详情页作者「其他作品」 | 一行，按最小 96dp 算出张数，每张 `weight(1f)` 平分剩余宽度 | 作品不足一行时用空位补齐，缩略图不会被拉大；各宽度下大小接近 |

宽度上限：

- 详情页信息区（标题、简介、Tag、作者分组、评论入口）随内容列铺满，不设宽度上限。简介是短文本，不按阅读正文限宽。
- 单列设置页沿用 `SettingPageColumn`，最宽 640dp，居中；外观页按自己的双栏规则（第 8 节）。
- 小说正文列最宽约 680dp，居中。
- 长篇阅读文字（小说正文）保持每行 40–60 个拉丁字符，中文约 32–40 字。

触控目标至少 48dp，目标之间至少相隔 8dp。Tag 视觉高度 32dp，触控高度补足到 48dp。

---

## 5. 颜色角色

页面代码只使用 `MaterialTheme.colorScheme` 的角色，不写十六进制色值，也不用 `.copy(alpha = …)`。

| 角色 | 用途 | 不要用在 |
| --- | --- | --- |
| `surface` | 所有页面底色、顶栏底色；详情页标题区直接铺在它上面 | — |
| `surfaceContainerLow` | 分组：设置行、我的页菜单与身份卡、详情页作者与评论分组。不加阴影 | 作品卡 |
| `surfaceContainer` | 导航：贴底导航栏（`ShortNavigationBar` 默认底色） | 内容容器 |
| `surfaceContainerHigh` | 作品卡（加 1dp 阴影）、Tag 底色、详情浮层按钮和页码胶囊、弹出菜单底色、外观页样机卡 | 设置行、信息分组 |
| `surfaceContainerHighest` | 作品卡内部再高一级的元素：页数和 AI 徽标、图片加载占位 | 页面级容器 |
| `primary` / `onPrimary` | 全屏唯一的强填充：详情页收藏 FAB；组件默认的选中态（选中的 ToggleButton、开启的 Switch、Tab 指示条） | 装饰、普通按钮 |
| `primaryContainer` | Main 页面右下角的主 FAB（插画 / 小说切换，FAB 默认色） | 普通按钮 |
| `secondaryContainer` | 辅助强调：回到顶部 FAB、选中的 FilterChip（组件默认）、弹出菜单的当前值胶囊、导航选中指示、关注按钮（FilledTonalButton） | 大面积底色 |
| `primary`（文字） | Tag 原名、设置分组标题、链接 | 正文 |
| `onSurfaceVariant` | 次要文字和图标、数字 | 主标题 |
| `tertiary` | 状态提示，例如下载中、新内容；保持全局一致 | 装饰 |
| `error` | 失败、删除等破坏性操作 | 其他提示 |

**分层速记：** 页面 `surface` → 分组 `Low` → 作品卡 `High` 加阴影 → 卡内元素 `Highest`。容器里的元素永远比所在容器高一级：Low 分组里的缩略图占位用 `surfaceContainer`，High 作品卡里的徽标用 `Highest`。

---

## 6. 共享组件与状态

### 6.1 标签、筛选与选择控件：按意图选

| 意图 | 控件 | 外形 | 示例 |
| --- | --- | --- | --- |
| 内容标记，点了跳转，没有选中态 | **Tag** | `surfaceContainerHigh` 实底、8dp、无描边、无对勾；「#原名」用 `primary`，译名用 `onSurfaceVariant` | 详情页标签、小说标签、搜索页的收藏标签 |
| 筛选当前列表的内容（单选或多选） | **FilterChip** | 现有 `PillFilterChip`：胶囊形，未选中带描边，选中为 `secondaryContainer` 加前置对勾 | 最新页筛选、搜索筛选弹层、收藏标签、日志级别 |
| 设置行里的单选 | **弹出菜单** | 现有 `SettingChoiceRow`：行尾显示当前值（8dp `secondaryContainer` 小胶囊加下拉箭头），点开 `DropdownMenu`（`surfaceContainerHigh`），选中项尾部打勾 | 浏览、搜索、AI 翻译等设置页的大多数选项 |
| 少量选项需要并排对比，切换后立刻能看到效果 | **连接式 ToggleButton 组** | 现有 `ConnectedChoices`：`ButtonGroupDefaults.connectedLeading/Middle/TrailingButtonShapes()`，选中项为 `primary` 填充；作为独立区块放在分组标题下，不塞进列表行 | 外观页的配色风格、深色模式 |
| 并列的内容页 | **Tabs** | `PrimaryTabRow` 或 `SecondaryTabRow` | 首页的插画/漫画 |

- **开关**只用 Switch，交互放在整行上（`role = Switch`），Switch 本身的 `onCheckedChange` 传 `null`。
- **弹出菜单是设置里单选的默认做法。** ToggleButton 组只在像外观页那样「选项很少、值得并排看、选了马上有反馈」时使用，不推广到所有设置项。
- **Tag 和 FilterChip 的区分**：Tag 实底、8dp、无描边、无对勾；FilterChip 胶囊形、有描边或对勾。两者不能长得一样。

禁止：Tag 加描边或对勾（会像未选中的 FilterChip）；FilterChip 用来跳转；为了统一把现有弹出菜单批量改成 ToggleButton 组；Tabs 和 ToggleButton 组互换。

### 6.2 作品卡 WorkCard

- `Surface(shape = medium, color = surfaceContainerHigh, shadowElevation = 1.dp)`，图片保持原始比例。
- 左上角徽标是 `full` 胶囊，底色 `Highest`，显示页数和 AI。
- 标题区是 `titleSmall` 标题、`labelMedium` 作者，加一个收藏 IconButton。
- 状态：
  - 按压：组件水波纹。
  - 已收藏：实心心形，`primary`。
  - 未收藏：描边心形，`onSurfaceVariant`。
  - 加载：`Highest` 色块占位，不放转圈。
- 用户关闭「卡片显示标题与作者」后，卡片只剩图片，仍保留 12dp 圆角和阴影。

### 6.3 分组 Group

两种分组，颜色相同，形状沿用各自现有的做法：

- **设置行**（设置各页、外观页「显示」）：沿用现有 `SettingRow` / `SettingSwitchRow` / `SettingChoiceRow`。
  - 每行是独立的 16dp 圆角 `ListItem`，行间 4dp，前置普通图标，不加图标底圆，不加 chevron。
  - 只改一处：容器色由 `cardContainer`（High）改为 `surfaceContainerLow`，不加阴影。
- **信息分组**（详情页作者、评论入口，我的页菜单）：`SegmentedListItem`，形状用 `ListItemDefaults.segmentedShapes(index, count)`（外 16dp，内 4dp），颜色用 `segmentedColors(containerColor = surfaceContainerLow)`，项间距 `SegmentedGap`。
- 状态：
  - 可点击行：水波纹。
  - 禁用：交给组件默认的不可用样式。
  - 只读信息行：不传 `onClick`。

**展示容器**不算分组：外观页样机卡用 28dp、`surfaceContainerHigh`，承托样机，和下方选项区分开。这是有意为之，保持现状。

### 6.4 按钮

- **收藏**是全 App 唯一的 `primary` 填充 FAB，只出现在作品详情的浮动工具栏里。
- **Main 页面右下角按钮组**（首页、排行、最新、搜索四页共用，沿用现状）：
  - 主 FAB 是插画 / 小说切换，`primaryContainer`（FAB 默认色）。
  - 回到顶部 FAB 在主 FAB 上方，间距 12dp，`secondaryContainer`，列表能向上滚动时才出现。
  - 两者颜色不同是有意的：主 FAB 负责切换内容类型，回到顶部是辅助操作。
  - 按钮组位于内容区右下角，在导航栏之上。
- **关注**：未关注时用 `FilledTonalButton`「关注」，已关注时用 `OutlinedButton`「已关注」。
- **下载、分享**放在浮动工具栏里，用标准 IconButton。
- 同一组按钮同尺寸；只有作品详情的收藏 FAB 靠填充色领先。

### 6.5 详情浮层

- 顶栏高 64dp，包括返回、回到首页、页码胶囊和更多。
  - 按钮用 `FilledTonalIconButton`，底色 `surfaceContainerHigh`，内容色 `onSurfaceVariant`。
  - 页码胶囊是 `full` 形状，底色 `surfaceContainerHigh`，数字等宽。
- 操作条用 `HorizontalFloatingToolbar`，带收藏 FAB 和下载、分享按钮。
  - 各宽度都悬浮在内容之上，不占布局高度：窄屏在屏幕底部居中，宽屏在右侧信息栏底部居中。
  - 列表底部留出工具栏的高度，滚到底时内容不被遮住。

### 6.6 导航

- 窄屏用 `ShortNavigationBar`：
  - 未开启液态玻璃导航时，用标准导航栏贴底，底色 `surfaceContainer`，不加阴影，不做悬浮胶囊。
  - 开启液态玻璃导航时，沿用现有的悬浮玻璃导航栏。
- 600dp 起用 `WideNavigationRail`，底色 `surface`。
- 两者的目的地和图标完全一致。

### 6.7 加载、空状态与错误

- 200ms–5s 的等待用 `LoadingIndicator`，下拉刷新用 `ContainedLoadingIndicator`。
  - 按钮里的等待（关注、发送、书签更新）用小尺寸 `LoadingIndicator`，尺寸沿用原来图标的大小，按钮不跳宽。
  - 有确定进度的过程（网页载入、配额用量）继续用线性进度条，不换成 `LoadingIndicator`。
  - 时长不定、常超过 5s 的长过程（数据迁移、AI 翻译）可以用 `CircularWavyProgressIndicator`。新代码不再用 `CircularProgressIndicator`。
- 列表首次加载用对应形状的占位块，不转圈：
  - 作品卡占位是 12dp（`medium`）的 `surfaceContainerHighest` 色块，没有阴影和动画。瀑布流用一组固定的宽高比，方形网格用 1:1，整行作品卡（小说卡、漫画追更卡）用整行色块。
  - 分组列表的占位用分段形状（`segmentedShapes(index, count)`），颜色 `groupContainer`，段间距 `SegmentedGap`。
  - 占位块作为真实列表里的项发出，直接继承列表的边距、列数和间距，不另画一层。
  - 公共实现在 `common/ui/.../compose/ui/ContentPlaceholders.kt`：`workCardPlaceholders()`（瀑布流和方形网格）、`novelCardPlaceholders()`（整行作品卡）、`segmentedPlaceholders(count)`（分组列表）。
  - 接入方式：用 `isPagingInitialLoading(loadStates, itemCount)` 判断，为真时在列表里发出占位项，同时给 `PagingContentState` 传 `showLoading = false`，关掉中央的加载指示器。空状态、错误状态和刷新失败提示照旧由 `PagingContentState` 负责。
  - 已接入：首页、排行、最新、搜索结果、收藏、漫画追更列表、通知。
- 空状态是一句说明加一个 tonal 按钮。错误状态说明原因，并给一个「重试」按钮。
- 半透明压暗遮罩（例如登录提交时盖住网页）用 `scrim` 角色，透明度在绘制时给（`drawRect(scrim, alpha = …)`），不用 `onBackground.copy(alpha = …)`，深色模式下才不会变成泛白。

---

## 7. 动效

- `MaterialExpressiveTheme` 默认使用 `MotionScheme.expressive()`。自定义动画一律取 `MaterialTheme.motionScheme`，不用 `tween()`。
  - 位置、尺寸、圆角用 spatial 规格，可以轻微回弹。
  - 颜色、透明度用 effects 规格，不回弹。
  - 小控件用 fast，面板和局部用 default，整屏用 slow。
- **详情浮层显隐：**
  - 顶栏和浮动工具栏同时出现、同时隐藏。
  - 不操作数秒后隐藏，点击画面切换显示。
  - 隐藏时淡出，并朝最近的屏幕边缘轻移，用 `AnimatedVisibility` 实现，不能只把 alpha 设为 0。
- **宽屏的操作条**同样悬浮，但压在信息栏而不是画面上，所以常驻显示，不随画面自动隐藏。
- **转场：**
  - 层级前进、后退用平台默认转场。
  - 顶级目的地之间先淡出再淡入，不横向滑动：旧页用 `fastEffectsSpec()` 淡出，新页用 `defaultEffectsSpec()` 淡入。
  - 用户开启「滑动切页」时，顶级目的地之间改为横向滑动，这是用户自选的效果，保留；滑动用 `slowSpatialSpec()`。
  - 底部弹层只滑动，不淡入淡出。
  - 若从作品卡到详情做共享元素，只让图片过渡（12dp → 0dp），文字不参与。
- **收藏切换：**心形在描边和实心之间切换，加 FAB 按压形变（组件自带），不额外做弹跳。
- 系统开启减少动效时，使用 `ReducedMotionScheme` 或退化为淡入淡出。

---

## 8. 宽屏适配

断点：600dp 以下为窄屏，600–840dp 为中等，840dp 以上为宽屏。

| 页面 | 窄屏 | 中等 | 宽屏 |
| --- | --- | --- | --- |
| 首页 | `Adaptive(150dp)` 瀑布流（约 2 列），贴底导航栏（液态玻璃开启时悬浮），右下角按钮组 | Rail 导航，`Adaptive(150dp)` 列，Tabs 左对齐、最宽 240dp，右下角按钮组 | 同中等，列数随宽度增加 |
| 作品详情 | 单栏：画面 → 信息区 → 相关作品 `Adaptive(150dp)` | 单栏：信息区铺满内容列，作者作品一行张数随宽度增加，相关作品 `Adaptive(150dp)` | 两栏：左侧画面，右侧信息栏（宽度 34%，限制在 400–480dp） |
| 设置 | 单列 | 单列，`SettingPageColumn` 最宽 640dp 居中 | 同中等 |
| 外观设置 | 单列：样机卡高 468dp，下面是选项 | 右栏放得下 320dp 时双栏：左样机卡，右选项（320–400dp） | 同中等；样机卡里并排显示浅色和深色两台样机 |
| 小说阅读 | 全宽正文 | 正文列居中，最宽约 680dp | 同中等；目录可作为左侧栏常驻 |

宽屏作品详情的细节：

- 左侧每页按视口完整显示：竖图按高度、横图按宽度，水平居中，页与页之间无缝，留白处是 `surface`。
- 顶栏浮在左侧画面区上，不操作时隐藏。
- 右侧信息栏的作者作品和相关作品同样按最小尺寸自适应，在 400–480dp 的栏宽里分别约 3–4 张和 2 列。
- 浮动工具栏悬浮在信息栏底部居中，不占布局高度，相关作品可以从它下面滚过。

桌面端补充：

- 悬停态交给组件默认。
- 常用操作提供快捷键：←/→ 翻页、Esc 返回、Ctrl/⌘+D 收藏。
- 可点击的卡片和标签显示手形指针。

---

## 9. 迁移指南

原则：只改容器颜色和明显的混用问题，现有控件和布局能留就留。

### 9.1 先改公共层

1. **拆分 `cardContainer`**（`common/ui/.../theme/SurfaceTones.kt`）。
   - 现在作品卡、信息分组、设置行都用 `surfaceContainerHigh`，这正是设置、我的、详情信息块「颜色和背景对比很怪」的原因。
   - 拆成两个 token：
     - `workCardContainer = surfaceContainerHigh`：给作品卡，以及外观页样机卡这类展示容器。
     - `groupContainer = surfaceContainerLow`：给设置行和信息分组，不带阴影。
   - `cardInset` 改为「所在容器再高一级」：Low 分组内用 `surfaceContainer`，High 作品卡内用 `Highest`。
2. **`SettingRows`**：`SettingRow` 的容器色改为 `groupContainer`。形状、4dp 行距、普通图标、`SettingChoiceRow` 的弹出菜单都不变。
3. **`InfoGroup` / `CommentEntryGroup`**（详情页）：从 28dp 卡片改为分段列表，外 16dp、内 4dp，使用 `groupContainer`，去掉阴影。
4. **`TagItem`**：从 8dp 描边改为 8dp 实底（`surfaceContainerHigh`），去掉描边。「#原名」用 `primary`，译名用 `onSurfaceVariant`。这样它和胶囊形的 FilterChip 一眼可分。
5. **`PillFilterChip`**：保持不变。
6. **作者「其他作品」列数**（`IllustGridDefaults.userWorkCells` / `artworkAuthorColumnCount`）：
   - 现在窄屏固定 3 列（最小 96 或 120dp），600dp 起 `Adaptive(120dp)`，同一张缩略图在不同宽度下大小差别明显。
   - 改为各宽度统一按最小 96dp 自适应。`ArtworkWorkRow` 现有的 `weight(1f)` 平分和空位补齐保持不变。
7. **首页顶栏的刷新按钮**可以去掉：用处不大，下拉刷新仍然保留。推荐用户按钮保留。
8. 以下文件按「是不是一件作品」决定用 `workCardContainer` 还是 `groupContainer`，只换颜色，不改结构：
   - `UserPreviewCard`、`PageControls`
   - `BookmarkedTagsScreen`、`BlockCommentsScreen`
   - `MangaSeriesContextCard`、`NovelSeriesContinueReadingCard`
   - `NotificationScreen`、`SearchSettingScreen`、`FileNameFormatScreen`
   - 外观页的 `MainPageSkeletons`（样机里的我的页、设置骨架随实际页面同步）

### 9.2 搜索

- 标签入口按内容选外形，点了都直接搜索：
  - 收藏标签（搜索页顶部）用 Tag 外形。
  - 热门标签沿用现有的封面方块：一张代表作配「#原名」和译名，底部渐变压字。它带作品封面，容器按作品卡处理（`workCardContainer` 加 1dp 阴影）。
  - 搜索历史和联想词用分段列表：`SegmentedListItem` 加 `segmentedShapes(index, count)`，颜色 `groupContainer`。历史每行尾部有删除按钮，可以逐条删除；条目多时按行扫读比一片 Tag 更快，不要改成 Tag。
- 结果页的作品网格和首页一致：卡片规则、列数和间距都相同。
- 筛选弹层（`FilterBottomSheet`、`SearchContentFilterControls`）保持现有控件，只检查容器色。

### 9.3 收藏

- 收藏网格的卡片和首页一致。
- 公开/非公开、收藏标签筛选、收藏弹层 `BottomBookmarkSheet` 保持现有控件。

### 9.4 小说

- 小说列表卡 `NovelItem` 按作品卡处理：`High`、12dp、1dp 阴影。封面小图用 8dp。
- 小说详情、元数据弹层和 `NovelReaderContent` 里的标签用 Tag 外形。
- **阅读器的正文就是这一页的「画面」，规则和作品详情相同：**
  - 正文直接铺在 `surface` 上，没有卡片，也没有圆角；控制栏浮层不操作时隐藏。
  - 正文从 `bodyLarge` 起；中文行高约为字号的 1.7–1.8 倍，正文列宽度上限见第 4 节。
- **行高的算法：** 行高 = 字号 × 1.75 + 用户行距，结果不低于字号。
  - 默认 16sp、行距 0 时为 28sp。
  - 用户设置里保存的「行距」仍是在基础行高上额外增减的 sp，默认 0，含义不变，所以老用户的设置不会跳变，设置页的「+N」显示也不变。
  - 算法只有一处：`NovelReaderBody.kt` 的 `novelReaderLineHeight()`。正文段落、翻译流式段落、简介卡和段落布局缓存键（`ParagraphLayoutCacheKey`）都调用它。分页和阅读进度依赖段落布局，所以不要在别处另写行高。
- **宽屏正文列：** 视口超过 680dp 时，多出的宽度平分到列表左右的 `contentPadding`。
  - 680dp 是整列宽度，包含段落两侧各 16dp 的内边距。
  - 封面、标题、标签、简介卡、评论入口、分隔线和正文都在这一列里对齐。两侧露出 `surface`。
  - 滚动区域仍然铺满视口，滚动条在屏幕右缘。
  - 进度缓存用的正文宽度和实际排版宽度共用同一个计算（`novelReaderContentWidthPx()`），两边必须一致，否则阅读位置恢复会失效。
- 阅读设置和章节目录沿用现有控件。章节目录目前是独立的系列页，宽屏常驻侧栏要先把它拆成可嵌入的组件，暂未做。

### 9.5 设置与我的

- 设置各页：只把 `SettingRow` 的容器色换成 `groupContainer`（见 9.1），其余不动。
  - 单选继续用弹出菜单（`SettingChoiceRow`）。
  - 开关继续用 `SettingSwitchRow`。
  - `AppLogScreen`、`BypassSettingEditor` 里的 `PillFilterChip` 保留。
- 外观页：保持现状，只改「显示」两行开关的容器色（视觉稿 `display` 屏）。
- 「我的」页：身份卡和功能菜单的容器色换成 `groupContainer`，形状和布局不变。
- 新增设置项时：先用弹出菜单或开关；只有符合 6.1 条件的少量选项才考虑 ToggleButton 组。

### 9.6 其他页面

- 漫画章节卡和系列卡按作品卡处理；评论入口用分段列表。
- 其余页面的 FilterChip、Tabs、弹出菜单保持现状，评审时只检查是否出现 Tag 和 FilterChip 长得一样的情况。
- 他人主页、评论、历史、关注、举报、登录、云屏蔽和 Main 页外壳按第 10 节评审过一轮，定下这些规则：
  - **一屏只有一个 `primary` 填充按钮。** 并列的次要操作（例如登录页的「注册」、空状态的「立即开启」）用 tonal。
  - **一组相关的设置或条目放进同一组分段列表**，不用 `Card` 加分隔线拼出分组。例如云屏蔽的配额和「添加标签 / 添加用户」是一组，已屏蔽的用户和标签各是一组。
  - **自绘行的禁用态**优先交给组件的 `enabled`。做不到时用 `outline` 色，不用透明度。
  - **操作结果提示**（例如「已导入 N 条」）用 `tertiary`，和下载中、新内容这类状态提示一致。
  - **页面里的小标题**（举报原因、云屏蔽分组标题）补 `heading()` 语义。只有图标的按钮补上可读的 `contentDescription`。
  - **有意保留的效果：** 他人主页背景图上的模糊、渐变遮罩和白字标题，热门标签封面上的渐变压字，液态玻璃导航，图片预览的黑底。这些是压在图片上的效果，文字颜色不随主题变化，不算违反第 5 节。

---

## 10. 评审清单

新页面或改动页面，提交前逐条确认：

- [ ] 一眼能看出这页的主角；作品画面没有被圆角、描边或常驻控件盖住。
- [ ] 只有「一件作品」用 `High` 加阴影的卡片；分组用 `Low`，不加阴影。
- [ ] 圆角都在第 2 节的刻度内；列表行、信息分组和作品卡不超过 16dp。
- [ ] Tag 和 FilterChip 外形能一眼分开；设置行单选用弹出菜单，ToggleButton 组只用于少量需要并排对比的选项。
- [ ] 没有为了统一而替换现有页面里用得顺手的控件。
- [ ] 全屏最多一个 `primary` 填充元素。
- [ ] 没有十六进制色值，也没有 `.copy(alpha = …)`；自定义动画用 `motionScheme`。
- [ ] 小字对比度至少 4.5:1，图标和控件至少 3:1；触控目标至少 48dp。
- [ ] 分别检查窄屏、600dp、840dp 和桌面宽度：宽屏展示的是更多内容，而不是被拉长的手机布局。
- [ ] 网格和缩略图行按最小尺寸自适应列数，不写死列数，也不给详情信息区加宽度上限。
- [ ] 区块标题带 `heading()` 语义；开关和单选的交互放在整行上。
