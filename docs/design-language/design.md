# PiPixiv 设计语言

本规范用于 Android、iOS 和桌面端的新页面设计与现有页面评审。整体遵循 Material 3 Expressive，主题配色的来源和默认值见根目录的 [DESIGN.md](../../DESIGN.md)。

- 第 1–8 节是全站通用规则，第 9 节是各页面的具体规则，第 10 节是提交前的评审清单。
- 规则后面写了原因的，原因就是取舍的依据。遇到规则没覆盖的情况，按原因推导，不要照搬字面。
- 落地样例是调试包「关于」里的「组件样张」页（`ComponentGalleryScreen`）。它按「设置分组、选项选择、表单类设置、标题层级、标签筛选与元信息、列表状态、卡片与信息块、弹出层」分区演示。新增或修改共享组件时，同步更新样张。

---

## 1. 设计原则

1. **作品优先。** 插画、漫画和小说正文是每个页面的主角，其他元素都给它让位。
   - 作品详情的画面占满宽度，不加圆角、描边、阴影或渐变，页与页之间无缝。
   - 顶栏和操作条浮在画面上，不操作时自动隐藏。
2. **用色阶和阴影区分容器。**
   - 页面底色用 `surface`。
   - 独立内容卡用 `ElevatedCard` 和默认 1dp 阴影。小说卡沿用组件默认底色，其他作品卡使用 `workCard`（`surfaceContainerHigh`）。
   - 设置分组和详情信息块用纯平分段容器，底色用 `groupContainer`。
3. **圆角按标准 M3 刻度取值，不刻意放大。**
   - 圆角用来表达「这是一个可点的块或控件」，不是装饰。
   - 列表行、信息分组和作品卡最大 16dp。28dp 只用于 M3 组件自带的对话框、弹层，以及少数整块展示容器（外观页样机卡、我的页身份卡）。
4. **控件按意图选用。**
   - 标签和筛选的外形必须能一眼分开。
   - 设置单选按选项数量和文案长度选择相连按钮组或菜单行（见 6.1）。
   - 菜单和底部弹层分别按 6.8 和 6.9 组织内容。
5. **Expressive 用在交互和状态上，不用在作品上。**
   - 这些地方可以用：按压和选中时的形变、连接式按钮组、浮动工具栏、弹簧动效、Emphasized 字重。
   - 作品画面不做任何形状遮罩或装饰。
6. **宽屏是展开，不是拉伸。** 窗口变宽时，展示更多列、第二栏或常驻操作，而不是把手机布局横向拉长。
   - 网格和缩略图行按最小尺寸自适应列数，元素在各宽度下大小接近，多出的宽度用来多放内容，不加宽度上限把内容挤在一侧。

---

## 2. 形状与圆角 Token

应用不覆盖 `Shapes`，直接使用 M3 默认刻度。代码里用 `MaterialTheme.shapes.*`，不写死 `RoundedCornerShape(x.dp)`；非 Composable 的默认值用 `ShapeDefaults.*`。

不在刻度上的值才写死，例如外观页手机样机的 24dp 屏幕圆角、预测返回动画的过渡圆角。

| Token | 值 | 用在 | 不要用在 |
| --- | --- | --- | --- |
| 无圆角 | 0dp | 详情页作品画面、全屏图片预览、小说阅读正文页 | 任何作品卡 |
| `extraSmall` | 4dp | 分段列表的内侧角（`ListItemDefaults.segmentedShapes` 自带） | 自定义容器 |
| `small` | 8dp | Tag、封面小图、通知缩略图 | 独立内容卡、分段容器 |
| `medium` | 12dp | 小说卡内封面、窄图网格卡（热门标签，`ElevatedCard` 默认值）、无标题方形插画封面、外观页色板的点按范围、下载选页缩略图 | 带信息区的作品卡外框、分段容器 |
| `large` | 16dp | 带信息区的独立内容卡、分段列表的外侧角 | 分段列表的内侧角、窄图网格卡 |
| `extraLarge` | 28dp | 组件自带的对话框和底部弹层、外观页样机卡、我的页身份卡、自定义配色弹层 | 分段列表行、普通作品卡 |
| `full` | 胶囊或圆形 | 按钮、ToggleButton 组两端、FilterChip（现有 `PillFilterChip`）、页码胶囊、作品徽标（页数、AI）、浮动工具栏、液态玻璃悬浮导航栏、头像 | 承载多行文字的容器 |

补充规则：

- **嵌套圆角 = 外圆角 − 内边距。** 带标题的插画卡由卡片裁切顶部 16dp 圆角，封面底部直角接标题区。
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
| 小说卡系列名、标题、元数据 | `labelMedium` 单行、`titleMedium` 最多两行、`bodySmall` 单行 | `primary`、`onSurface`、`onSurfaceVariant` |
| 列表主文本、辅助文本 | ListItem 默认（`bodyLarge`、`bodyMedium`） | `onSurface`、`onSurfaceVariant` |
| 简介、说明 | `bodyMedium` | `onSurface` |
| 标签 | `labelLarge` | 原名 `primary`，译名 `onSurfaceVariant` |
| 数字（浏览、收藏、日期、ID、页码、评论数） | `labelLarge`、`labelMedium`，等宽数字 | `onSurfaceVariant` |
| 小说正文 | 从 `bodyLarge` 起，由用户调节 | `onSurface` |

数字统一使用等宽数字（`TextStyle.tabularNumbers`），滚动或刷新时不跳宽。

中文和英文、数字之间加半角空格，计数也一样，如「286 件作品」「4 章」「第 3 页」。规则见 9.6 的「文案」。

---

## 4. 间距

基于 8dp 网格，可用值为 `4 / 8 / 12 / 16 / 24 / 32 / 48`dp。

| 项目 | 窄屏（<600dp） | 600dp 及以上 |
| --- | --- | --- |
| 页面左右边距 | 16dp | 24dp |
| 瀑布流卡片间距（`IllustGridSpacing.cardGap`） | 8dp | 12dp |
| 分段列表项间距 | `ListItemDefaults.SegmentedGap` | 同左 |
| 分组与分组之间 | 8–16dp | 16–24dp |
| 区块标题 | 上 16dp，下 4dp | 同左 |
| 设置分组标题 | 左 16dp，上 20dp，下 8dp | 同左 |
| 作品卡标题区内边距 | 左 12dp，右 4dp（留给收藏按钮），上 4dp，下 6dp | 同左 |
| 列表末尾、FAB 和悬浮工具栏的离底距离 | 按 4.1 的底部基线计算 | 同左 |

网格列数（都按最小尺寸自适应，不写死列数）：

| 位置 | 列数规则 | 说明 |
| --- | --- | --- |
| 首页、收藏、搜索结果的瀑布流 | `StaggeredGridCells.Adaptive(150dp)` | 即现有「自动」列数，手机约 2 列 |
| 详情页相关作品 | `Adaptive(150dp)`，与首页相同 | 卡片规则和首页一致 |
| 详情页作者「其他作品」 | 一行，按最小 96dp 算出张数，每张 `weight(1f)` 平分剩余宽度 | 作品不足一行时用空位补齐，缩略图不会被拉大；各宽度下大小接近 |
| 用户主页概览的插画、漫画和收藏缩略图 | 按容器可用宽度、最小 96dp 和列间距计算列数，最多两行 | 末行空位与实图等宽 |
| 小说列表和主页小说预览 | 卡宽按 360dp 自适应加列，每列最宽 440dp | 按当前面板扣除列表内边距后的宽度排版，窄于 360dp 时用一列，列组居中 |

宽度上限：

- 详情页信息区（标题、简介、Tag、作者分组、评论入口）随内容列铺满，不设宽度上限。简介是短文本，不按阅读正文限宽。
- 单列设置页（含首页）、登录与举报表单引用 `SingleColumnWidths.Form`，含左右内边距最宽 640dp，水平居中。输入区与底部提交按钮对齐。分栏内按实际栏宽布局，外观页沿用第 8 节的双栏规则。
- 小说正文列最宽约 680dp，居中。
- 长篇阅读文字（小说正文）保持每行 40–60 个拉丁字符，中文约 32–40 字。

触控目标至少 48dp，目标之间至少相隔 8dp。Tag 视觉高度 32dp，触控高度补足到 48dp。评论头像保持 40dp 视觉尺寸，头像和表情面板的每个表情均提供至少 48 × 48dp 的点击区域。小说卡的系列名是卡内文字链接，按 9.4 使用文字行高。

### 4.1 底部安全区与悬浮控件

内容画到屏幕最底边（edge-to-edge），滚动中途可以从透明的手势条下面穿过；滚到末尾时，最后一项完整停在悬浮控件或手势条上方。工具都在 `common/ui/.../layout/MainNavigationInsets.kt`。

- **视口只让开顶部和左右。**
  - `Scaffold` 传 `contentWindowInsets = pageContentWindowInsets()`，滚动容器用 `Modifier.pageViewportPadding(innerPadding)`。
  - 不对滚动容器或它的外层用 `navigationBarsPadding()`，也不用含底部的 `padding(innerPadding)`。这两种写法都会把视口截短，底部露出一条纯色边。
  - 底部也不加不透明遮罩。
- **底部留白放在滚动内容里面。** `Lazy*` 用 `contentPadding` 的 `bottom`，`verticalScroll` 用内容末尾的留白。
- **底部基线**用 `effectiveBottomBaseline()`：
  - 液态玻璃悬浮底栏取底栏实测高度，已含导航栏高度。
  - 固定短底栏已经从子页视口扣掉，基线为 0，不再叠导航栏高度。
  - 侧栏和独立二级页取系统导航栏高度。
- **列表尾距和 FAB 位置从同一条基线算。** 列表尾距用 `baseline.fabContentBottomPadding(fabCount, overlayHeight)`，FAB 底边在基线上方 `PageFabBottomSpacing`（16dp）。不能列表算了基线、FAB 所在的 `Scaffold` 却把导航栏排除掉。

| 底部悬浮物 | 列表尾距 |
| --- | --- |
| 无 | 基线 + 16dp；设置类单列页、阅读中心和系列页取基线 + 24dp |
| 单个 56dp FAB | 基线 + 88dp（16 + 56 + 16） |
| 两个纵向 FAB，间距 `PageFabSpacing`（12dp） | 基线 + 156dp（16 + 56 + 12 + 56 + 16） |
| 悬浮工具栏、分页条、提示条等实测高度的控件 | 基线 + max（控件占位，FAB 占位）+ 16dp |

- **带 FAB 的父页把尾距传给子列表。** 发现、动态页的各子 Tab 都用父页双 FAB 的尾距。同一个列表单独打开时，按自己页面的 FAB 数量计算。
- **贴底的不透明输入栏**（评论页）不算悬浮物。列表视口在输入栏顶边结束，不滚到它后面，内部尾距 16dp。
- **提示条**（`SnackbarHost`、待恢复提示）放在 FAB 上方，不和 FAB 重叠。
- **键盘弹起时**，导航栏和输入法取并集，即 `max(导航栏, 输入法)`，只消费一次，不叠加。搜索输入页的 FAB 落在这个值上方 16dp，列表尾距按它加 88dp。
- **有输入框和提交按钮的页面与弹层**，优先保证提交按钮可点：
  - 提交按钮或操作行固定在键盘或导航栏上方。
  - 上方内容在剩余高度里滚动。弹层里的写法是 `weight(1f, fill = false)` 加 `verticalScroll`。
  - 不按窗口高度的固定比例写死某块区域的高度。
  - 多行输入框限制可见行数，超出部分在框内滚动：评论 4 行，Token、Cookie 5 行。
  - 需要撑满剩余高度的说明框，保底高度 120dp（举报详情）。
- **底部弹层**由 `ModalBottomSheet` 默认的 `contentWindowInsets` 处理导航栏，内容只再留 16dp，不再加 `navigationBarsPadding()`。

---

## 5. 颜色角色

整套界面只有一个 `ColorScheme`：默认跟随壁纸取色，否则由种子色生成，来源见 [DESIGN.md](../../DESIGN.md)。页面代码只使用 `MaterialTheme.colorScheme` 的角色：
- 不写十六进制色值，也不用 `.copy(alpha = …)`（唯一例外为 `NovelReaderTheme.kt` 中的小说阅读器专用护眼纸张主题色板，仅限于主题文件级定义，且正文与辅助文字均保持 ≥ 4.5:1 对比度）。
- 不按亮暗模式写分支（不调用 `isSystemInDarkTheme()` 选颜色），亮暗差异由配色方案本身给出。

| 角色 | 用途 | 不要用在 |
| --- | --- | --- |
| `surface` | 页面底色、详情页标题区 | — |
| `surfaceContainerLow` | `ModalBottomSheet` 和小说 `ElevatedCard` 的原生底色 | 页面分段行 |
| `surfaceContainer` | 页面分段卡与设置行（`groupContainer`）、贴底导航栏 | 作品卡底色 |
| `surfaceContainerHigh` | 常规作品卡底色（`workCard`）、小说卡的标签胶囊、分组内强调（`groupInset`）、底部弹层的分段行和菜单组（`sheetMenu`）、Tag、图片上的浮层按钮与页码胶囊 | 普通页面分段行、不在弹层里的菜单 |
| `surfaceContainerHighest` | 卡内元素（`workCardInset`）：封面加载占位、用户卡头像占位 | 页面级容器 |
| `primary` / `onPrimary` | 一屏最多一个主填充按钮（`FollowButton` 的未关注态不计入）；开启的 `Switch`、Tab 指示条等组件默认状态色 | 装饰、普通按钮 |
| `primaryContainer` | 内容类型切换 FAB（Main、收藏、历史、搜索结果共用）的默认底色 | 普通按钮 |
| `secondaryContainer` / `onSecondaryContainer` | 回到顶部、登录页网络设置等辅助 FAB；小说系列页的继续阅读卡；组件默认的未选 tonal 按钮、选中筛选项和导航指示 | 大面积底色 |
| `secondary` / `onSecondary` | 相连按钮组的选中按钮 | 页面级容器 |
| `primary`（文字） | Tag 原名、设置分组标题、链接 | 正文 |
| `onSurfaceVariant` | 次要文字、图标和图片浮层按钮的内容 | 主标题 |
| `tertiary` | 状态提示，例如下载中、新内容 | 装饰 |
| `error` | 失败、输入校验错误 | 危险菜单项 |

**分层速记。** 页面用 `surface`。小说卡用 Low，标签用 High。其他独立作品卡用 `workCard`（High），卡内占位用 `workCardInset`。页面分段行用 `groupContainer`，组内强调用 `groupInset`。底部弹层用组件默认底色，操作行和弹层里的菜单组用 High。其他菜单和对话框用组件默认配色。

**容器色阶。** 层次靠 surface 系列的色调（HCT 明度）拉开。下表是 M3 标准方案的取值，亮色和深色方向相反：

| 角色 | 亮色 | 深色 |
| --- | --- | --- |
| `surfaceContainerLowest` | 100 | 4 |
| `surface` | 98 | 6 |
| `surfaceContainerLow` | 96 | 10 |
| `surfaceContainer` | 94 | 12 |
| `surfaceContainerHigh` | 92 | 17 |
| `surfaceContainerHighest` | 90 | 22 |
| `secondaryContainer` | 90 | 30 |

由这张表得出的取舍：

- **相邻两档只差 2–5，叠放的两层要拉开距离。** 分段行用 Container，组内强调用 High。普通作品卡用 High，占位用 Highest。小说卡的标签用 High，与 Low 卡底隔开两档。
- **tonal 按钮不放在卡片和分段行上做两态。** 亮色下 `secondaryContainer`（90）和卡片、分段行（92、94）几乎同色，按钮没有边界。所以两态动作用 `Button` 和 `OutlinedButton`（见 6.4）。
- **继续阅读卡用 `secondaryContainer`。** 它直接放在 `surface` 上，和旁边的分段容器拉开足够距离，一眼能认出是当前的主操作。
- **弹层里的行升到 High。** 底部弹层是 Low（96 / 10），行和菜单组用 High，和面板隔开两档。

**组件颜色只在三处覆盖，原因都是默认色和下面那一层太近：**

- 插画、漫画和用户卡的 `ElevatedCard` 传 `colors = workCardColors()`，使大面积封面与页面背景分层。小说卡保留组件默认配色。
- `ModalBottomSheet` 和 `DropdownMenuGroup` 的默认底色同为 `surfaceContainerLow`，弹层里的行和菜单会融进面板。弹层内的分段行和菜单组传 `sheetMenu`（`surfaceContainerHigh`，与对话框同级），单选项的项底色同步传 `sheetMenu`。
- 页面上的分段行统一传 `segmentedColors(containerColor = groupContainer)`，各页面取同一档，不依赖组件默认值。

亮暗模式用同一个角色，不加分支。`SurfaceTones.kt` 集中定义 `groupContainer`、`groupInset`、`workCard`、`workCardInset`、`sheetMenu` 和 `workCardColors()`，新代码从这里取，不在页面里重新指定 surface 档位。

---

## 6. 共享组件与状态

### 6.1 标签、筛选与选择控件：按意图选

| 意图 | 控件 | 外形 | 示例 |
| --- | --- | --- | --- |
| 内容标记，点了跳转，没有选中态 | **Tag** | `surfaceContainerHigh` 实底、8dp、无描边、无对勾；「#原名」用 `primary`，译名用 `onSurfaceVariant` | 详情页标签、小说标签、搜索页的收藏标签 |
| 只读元信息、协议能力或状态徽标，不可点按 | **MetaPill** | 胶囊形（`CircleShape`）、无描边、无对勾、`labelSmall`；常规用与底面拉开色阶的中性 surface，能力强调可用 `secondaryContainer`，状态提示可用 `tertiaryContainer` | 作品页数与 AI 标、模型规格与运行时版本、AI 服务预设的协议与模型数标签 |
| 筛选当前列表的内容（单选或多选） | **FilterChip** | 现有 `PillFilterChip`：胶囊形，未选中带描边，选中为 `secondaryContainer` 加前置对勾 | 最新页筛选、搜索筛选弹层、收藏标签、日志级别 |
| 设置单选，多于 4 个选项、文案较长、低频配置或需避免按钮组堆叠 | **菜单行** | `SettingChoiceRow`（支持可选 `supportingText`）整行可点，行尾用 `ListTrailingDropdown` 显示当前值和下拉三角，点开单组菜单完整展示各选项 | 应用语言、作品展示列数、宽屏布局、全屏翻页与滚轮行为 |
| 设置单选，2–4 个均衡短选项的高强调焦点 | **相连按钮组** | `SettingConnectedChoices` 使用 `FilledTonalToggleButton` 和默认 tonal 配色，未选用 `secondaryContainer`，选中用 `secondary`。按钮高 40dp、等宽、单行省略（无展开态，禁止截断） | 外观页的配色风格、深色模式，浏览设置的预览图片质量 |
| 并列的内容页 | **Tabs** | `PrimaryTabRow` 或 `SecondaryTabRow` | 首页的插画/漫画 |

- **开关**只用 Switch，交互放在整行上（`role = Switch`），Switch 本身的 `onCheckedChange` 传 `null`。**严禁用 2 格相连按钮组替代「关闭 / 开启」二态开关**；跨平台选项数不同时（如移动端 2 态、桌面端 3 态），移动端用 `SettingSwitchRow`，桌面端用 `SettingChoiceRow`。
- 整节只有一个选择时，相连按钮组直接放在页面背景上。多行分组内用 `SettingChoiceGroupRow`。外层卡片不可点，按钮组放在标题下方，左缘与图标对齐。**避免在同一分组或同一页面连续堆叠多个按钮组**（同分组通常最多 1 个焦点项）；因为 `SettingChoiceRow` 已支持 `supportingText`，不得以「需要说明文字」为由改用按钮组。选项存在长短悬殊（如 `2 / 3 / 4 / 自适应`）或在 320dp `1.3x`、多语言下会截断时，一律改用 `SettingChoiceRow`。
- 菜单行的当前值用 `labelLarge` + `primary`，单行省略，最宽 160dp。后面隔 4dp 接 20dp 同色实心三角，展开时用 `fastSpatialSpec()` 旋转 180°。搜索筛选和收藏筛选弹层里的选择行也这样显示，没有当前值时只显示三角。
- **Tag、FilterChip 与 MetaPill 的区分**：Tag 实底、8dp、无描边、无对勾且可点跳转；FilterChip 胶囊形、有描边或对勾且可切换筛选；MetaPill 胶囊形、无描边、无对勾且严格只读。三者不能混淆。
- **严禁使用中点（`·`）拼接多个元信息、状态、属性或标签**（例如「3 个模型 · 支持 Responses」「默认 · host」）。原因：中点拼接把不同维度的属性压成单行字符串，在窄屏、大字体或较长语种下极易被截断，也会削弱信息层次。多项并列属性须拆分为独立的只读标签（`MetaPill` 置于 `FlowRow` 中自然换行）或拆成独立行/列展示。
- **只读标签文案去冗余前缀**：在 `MetaPill` 等紧凑标签内直接展示简洁的名词或协议名（如 `Responses`、`Chat Completions`），不加冗余前缀。

禁止给 Tag 加描边或对勾。筛选用 `FilterChip`，并列内容页用 `Tabs`，短选项用相连按钮组，只读元信息用 `MetaPill`。

### 6.2 作品卡 WorkCard

- 独立内容卡用 `ElevatedCard` 和默认 1dp 阴影。小说卡直接使用组件默认配色，其他作品卡传 `workCardColors()`。
- 带信息区的卡片圆角用 `MaterialTheme.shapes.large`（16dp）。热门标签这类单卡很窄的方图网格用 `ElevatedCard` 默认的 `shapes.medium`（12dp），不传 `shape`。
- 用户主页概览的自适应缩略图也用 `ElevatedCard`（`workCardColors()`、`shapes.medium`），兜住白底插画的边界。
- 作品卡、小说卡、用户卡、漫画章节卡和稍后读卡都用这套容器。卡片间距取 8–12dp。
- 横向 `LazyRow` 用 `contentPadding` 为阴影留出空间。
- 瀑布流封面保持原比例，方形网格用方图。底部信息区沿用卡片底色。
- 插画卡标题用 `titleSmall`，作者用 `labelMedium`。收藏用 `IconButton`。
- 封面加载占位用 `workCardInset`，不放转圈。封面上的页数、AI 等徽标按 6.5 浮于图片的控件处理，用 `MetaPill` 默认的中性 `surfaceContainerHigh`。用户卡头像占位、缩略图空位用 `workCardInset`。
- 已收藏用实心心形和 `primary`。未收藏用描边心形和 `onSurfaceVariant`。
- 关闭「卡片显示标题与作者」后直接显示圆角封面，收藏按钮叠在右下角。封面使用调用方传入的形状，没有卡片阴影。

### 6.3 分组 Group

- 设置分组、详情页信息、评论入口和我的页菜单用分段容器。外侧大圆角，内侧小圆角，项间用 `ListItemDefaults.SegmentedGap`。
- 标准行用 `SegmentedListItem` 和 `ListItemDefaults.segmentedShapes(index, count)`。底色用 `groupContainer`，无阴影。
- `SettingGroup` 提供组内位置，设置行通过 `settingSegmentShapes()` 取形状。组外按单行处理。
- 设置行用普通前置图标。站内跳转省略行尾箭头，外部链接用 `OpenInNew`。开关行显示 `Switch`。
- 行尾文字统一用 `common/ui` 的三个组件，左侧都留 8dp，避免副标题换行后贴住行尾：
  - `ListTrailingValue`：可编辑的当前值，如「180 秒」。`labelLarge` + `primary`，单行，最宽 160dp。
  - `ListTrailingDropdown`：下拉的当前值加三角，规则见 6.1。
  - `ListTrailingMeta`：只读计数和元信息，如屏蔽条数、评论数、文件大小。`bodyMedium` + `onSurfaceVariant`，单行。
- 开关、图标按钮、外链图标、徽标、勾选标记和展开箭头不用这三个组件。
- 可点击行用组件水波纹，禁用态交给组件。只读行省略 `onClick`。
- 同组里首行是图标、其余行是头像时（如云端屏蔽的「添加屏蔽用户」），把图标包进与头像同宽（40dp）的透明 `Box` 居中，各行文字左缘对齐。
- 长列表的单行删除立即生效，底部弹出带「撤销」的 `Snackbar`（`showUndoSnackbar`），不弹确认框。再删一行时新提示替换旧提示。即时写入服务器的删除（云端屏蔽）保留确认框，不做撤销。
- 自定义信息内容可以用纯平 `Surface`，例如 `InfoGroup` 复用分段形状和底色。
- 外观页样机卡用 28dp 的 `ElevatedCard`，配色和其他独立卡一样用 `workCardColors()`，阴影取默认值。

### 6.4 按钮

- 一屏最多一个 `primary` 填充按钮，`FollowButton` 的未关注态不计入。小说系列页和漫画系列页的整宽追更按钮用 `SeriesWatchButton`：未追更用 `Button`（默认 `primary`），已追更用 `OutlinedButton`，不用 tonal 变体。
- 内容类型切换 FAB（插画 / 小说）是所在页面的主操作，用默认 `primaryContainer`。Main、收藏、历史和搜索结果共用这一按钮。
- 回到顶部 FAB 在 Main 主 FAB 上方，间距 12dp，列表能向上滚动时才出现。按钮组位于导航栏之上。
- 回到顶部 FAB 用 `secondaryContainer` / `onSecondaryContainer`。小说阅读页不放 FAB，进度控制、翻章与高频阅读入口收在底部阅读 Dock 里，见 9.4。
- 登录入口无返回按钮时，网络设置 FAB 是辅助操作，用 `secondaryContainer` / `onSecondaryContainer`。有返回按钮时，网络设置放在顶栏。
- 关注按钮统一用 `FollowButton`。未关注用 `Button`（默认 `primary`），已关注用 `OutlinedButton`，不用 tonal 变体：这些按钮常放在卡片和分段行上，亮色下 tonal 底色和容器几乎同色，已做的状态会看不出按钮边界（见第 5 节）。两态的高度、内边距、字阶和宽度一致，切换时不跳动。
- `FollowButton` 和 `SeriesWatchButton` 都基于二态动作按钮 `BinaryActionButton`，其他「做了 / 已做」两态的动作也用它。默认按较长的文案自适应宽度，传入 `fillMaxWidth()` 时整宽。更新中图标换成同尺寸的加载指示器，按钮暂不可点。
- 详情工具栏的收藏 FAB 用工具栏默认配色，下载和分享用标准 `IconButton`。
- 夹在分段卡片之间的通栏次要按钮用 `FilledTonalButton`，不用 `OutlinedButton`，例如云端屏蔽的「将云端屏蔽导入本地」。

### 6.5 详情浮层

- 顶栏高 64dp，包括返回、回到首页、页码胶囊和更多。
  - 详情顶栏和图片预览的浮层按钮用 `FilledTonalIconButton`，保留中性的 `surfaceContainerHigh` 底色和 `onSurfaceVariant` 图标。
  - 详情和预览的页码胶囊用 `full` 形状和 `surfaceContainerHigh` 底色，数字等宽，文字用 `onSurface`。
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
- 内容列表不画骨架占位。列表为空且正在加载时，用 `PagingContentState` 在页面中央显示加载指示器。已有内容时刷新，只显示顶部下拉指示器。
  - 居中加载先隐藏 150ms 再淡入，请求在这之前返回就不出现；数据到达时随列表出现淡出。
  - 顶部下拉指示器只跟随列表请求，请求返回就收起，不等缩略图加载。从空列表开始的那一轮加载只用居中加载，不出现顶部指示器。历史页云端列表沿用此规则，本地列表因数据库变化重新加载时保留已有内容，顶部不显示刷新态。
- 信息类页面首次加载时使用居中的 `LoadingIndicator`。
- 空状态是一句说明。用户能自己添加内容的页面，在说明下方放一个首次添加的 `FilledTonalButton`（`ContentEmptyState(action = …)`），例如屏蔽标签页的「添加屏蔽标签」。有内容后只保留顶栏的 `+`。
- 错误状态说明原因，并给一个「重试」按钮。
- 半透明压暗遮罩（例如登录提交时盖住网页）用 `scrim` 角色，透明度在绘制时给（`drawRect(scrim, alpha = …)`），不用 `onBackground.copy(alpha = …)`，深色模式下才不会变成泛白。
- 预测性返回是遮罩颜色的例外。返回目的页在绘制阶段使用 `drawRect(color = destinationScrim, alpha = 0.18f)`，其中 `destinationScrim` 取 `onBackground`。浅色目的页压暗，深色目的页略微提亮，让前景卡片边界始终可辨。

### 6.8 菜单

- 用 `DropdownMenuPopup` 承载菜单。每组用 `DropdownMenuGroup(shapes = MenuDefaults.groupShape(index, count))`。
- 单选用 `SelectableDropdownMenuItem`，多选用 `CheckableDropdownMenuItem`，纯操作用 `DropdownMenuItem`。项形状取 `MenuDefaults.itemShape(index, count)`。
- 纯文字选择项省略前置图标，文字从同一左缘起排。选中时才在行尾放对勾，对勾放在前面会让选中项的文字右移，和其他项对不齐。
- 同类操作放一组。常规与危险操作分两组，组间用 `MenuDefaults.GroupSpacing`。
- 菜单和对话框用组件默认配色。例外是嵌在底部弹层里的菜单：弹层默认底色与菜单组相同，深色下会融在一起，所以菜单组传 `containerColor = sheetMenu`（`surfaceContainerHigh`）。`SelectableDropdownMenuItem` 自带与默认菜单组同色的项底色，组升色后要同时传 `colors = MenuDefaults.selectableItemColors(containerColor = sheetMenu)`，否则选项会裂成一块块；`DropdownMenuItem` 项底色透明，不用传。顶栏、设置页等不在弹层里的菜单不改。危险菜单项沿用默认文字色，图标用 `onSurfaceVariant`。
- 菜单锚定在触发点上。行尾下拉用 `ListTrailingDropdownMenu`，菜单从行尾的当前值和三角下方右对齐弹出，不贴着整行左缘盖住下方各行的标题。按钮触发的菜单锚定在按钮上。
- 面板内随数据增长的长列表菜单（收藏标签、收藏月份等）用 `ScrollableDropdownMenuGroup`，组高限约 320dp，超出部分在组内滚动，加载更多、重试等操作组留在滚动组外。行尾下拉同时传 `fitBelow = true`：下方剩余空间够放一段列表时菜单按剩余空间收短往下弹，不够时往上翻，底边停在触发点上缘，不盖住当前值。

### 6.9 底部弹层

- 面板用 `ModalBottomSheet` 的默认底色 `surfaceContainerLow`。
- 操作行用 `SegmentedListItem` 和 `ListItemDefaults.segmentedShapes(index, count)`，底色用 `segmentedColors(containerColor = surfaceContainerHigh)`。
- 弹层里的下拉菜单组同样升到 `surfaceContainerHigh`（`sheetMenu`），锚定在行尾触发点上，见 6.8。
- 内容左右和底部各留 16dp。导航栏空间由默认 `contentWindowInsets` 处理。
- 组内用 `SegmentedGap`，组间留 16dp。示例见 `ImageActionSheetContent` 和 `NovelBottomSheetContent`。
- 单选面板点按即选中并收起，省略确认按钮。需要提交的多选或复杂筛选在底部放确认按钮。
- 把整页列表搬进弹层时（如阅读器的章节目录），面板沿用原页面的 `surface` 底色，卡片和标签的层级跟页面上一致。

### 6.10 表单与输入

- **设置项用值行加对话框。** 行上显示当前值，点按打开编辑对话框，确认时校验，通过后立即保存该项，见 9.5。设置页不平铺输入框，也不设整页的「保存」按钮。
- **要一次填完再提交的流程，直接在页面上放输入框。** 例如登录页的 Token、Cookie 和举报页。逐项弹对话框会打断填写。
  - 提交按钮固定在键盘或导航栏上方，上方内容可滚动，见 4.1。
  - 多行输入限制可见行数，超出部分在框内滚动。
- 数值字段用数字键盘。字段说明和允许范围放在输入框下方，不放进列表副标题。
- 输入无效时标红，保留用户已填的内容。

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
  - 从作品卡到详情的共享元素只绑定封面，详情画面用直角。
- **收藏切换：**心形在描边和实心之间切换，加 FAB 按压形变（组件自带），不额外做弹跳。
- 系统开启减少动效时，使用 `ReducedMotionScheme` 或退化为淡入淡出。

---

## 8. 宽屏适配

断点：600dp 以下为窄屏，600–840dp 为中等，840dp 以上为宽屏。

| 页面 | 窄屏 | 中等 | 宽屏 |
| --- | --- | --- | --- |
| 首页 | `Adaptive(150dp)` 瀑布流（约 2 列），贴底导航栏（液态玻璃开启时悬浮），右下角按钮组 | Rail 导航，`Adaptive(150dp)` 列，Tabs 左对齐、最宽 240dp，右下角按钮组 | 同中等，列数随宽度增加 |
| 作品详情 | 单栏：画面 → 信息区 → 相关作品 `Adaptive(150dp)` | 单栏：信息区铺满内容列，作者作品一行张数随宽度增加，相关作品 `Adaptive(150dp)` | 两栏：左侧画面，右侧信息栏（宽度 34%，限制在 400–480dp） |
| 单列设置与表单 | 单列 | 设置首页及子页、登录与举报表单最宽 640dp 居中 | 同中等，分栏时按栏宽计算 |
| 小说卡片列表 | 一列 | 按第 4 节随可用栏宽加列 | 单栏可排两列或更多。分栏时同样按来源栏的实际宽度加列，放不下第二列时单列居中 |
| 外观设置 | 单列：样机卡高 468dp，下面是选项 | 右栏放得下 320dp 时双栏：左样机卡，右选项（320–400dp） | 同中等；样机卡里并排显示浅色和深色两台样机 |
| 小说阅读 | 全宽正文 | 独占全屏页，正文列居中，最宽约 680dp | 同中等，不进入详情分栏，章节目录用底部弹层 |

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

## 9. 页面规则

各页面在第 1–8 节之外的具体约定。新页面先找同类页面照着做；本节和第 1–8 节冲突时，以第 1–8 节为准，并回来修正本节。

### 9.1 公共组件

页面不自己拼样式，先用下面这些公共组件。需要新样式时，先改公共组件和组件样张，再改页面，各页面才不会各自走样。

| 组件 | 约定 |
| --- | --- |
| `SurfaceTones.kt` | 容器颜色角色和 `workCardColors()`，见第 5 节 |
| `MainNavigationInsets.kt` | 底部基线和列表尾距，见 4.1 |
| `SettingRow`、`SettingSwitchRow`、`SettingChoiceRow` | 复用分段形状与配色；选择行打开 6.8 的单组菜单 |
| `InfoGroup`、`CommentEntryGroup` | 分段形状加 `groupContainer`，无阴影；评论入口是单行分段组件 |
| `TagItem` | 8dp 圆角、`surfaceContainerHigh` 实底；「#原名」用 `primary`，译名用 `onSurfaceVariant` |
| `PillFilterChip` | 胶囊形加前置选中对勾，见 6.1 |
| `BinaryActionButton` | 「做了 / 已做」两态的动作按钮，见 6.4 |
| `PagingContentState` | 列表的居中加载、空状态和错误状态，见 6.7 |
| `IllustGridDefaults.userWorkCells()`、`artworkAuthorColumnCount()` | 作者其他作品按最小 96dp 自适应，缩略图等宽，空位补齐 |

按用途选容器的现有例子：

- 用户卡 `UserPreviewCard` 是独立内容卡：`ElevatedCard` 加 `workCardColors()`，头像占位用 `workCardInset`。
- 收藏标签页和屏蔽评论页的条目用分段列表。
- 作品详情里的漫画系列信息块 `MangaSeriesContextCard` 用 `groupContainer` 的纯平 `Surface`。小说系列页的继续阅读卡用 `secondaryContainer`，见 9.4。
- 通知页按位置取分段形状，未读行用 `groupInset`。
- 分页条 `PageControls` 的页码胶囊用 `surfaceContainerHigh`。
- 外观页的主页面样机（`MainPageSkeletons`）按实际页面取容器。主页面框架调整时，同步修改样机。
- 首页顶栏保留推荐用户入口，刷新用下拉操作。

### 9.2 搜索

- 标签入口按内容选外形，点了都直接搜索：
  - 收藏标签（搜索页顶部）用 Tag 外形。
  - 热门标签使用封面方块：一张代表作配「#原名」和译名，底部渐变压字。单卡很窄，容器用 `ElevatedCard` 默认的 12dp 圆角加 `workCardColors()`，封面占位用 `workCardInset`。
  - 搜索历史和联想词用分段列表：`SegmentedListItem` 加 `segmentedShapes(index, count)`，颜色 `groupContainer`。历史每行尾部有删除按钮，可以逐条删除；条目多时按行扫读比一片 Tag 更快，不要改成 Tag。
- 结果页的作品网格和首页一致：卡片规则、列数和间距都相同。
- 搜索筛选弹层用 `ModalBottomSheet` 默认底色，「应用」按钮固定在弹层底部，内容可滚动时上方加分隔线（与收藏筛选弹层一致）。

### 9.3 收藏

- 收藏网格的卡片和首页一致。
- `BottomBookmarkSheet` 一次编辑公开状态和收藏标签，最后提交。

### 9.4 小说

- 小说列表项共用 `NovelItem` 和底层 `NovelCard`。卡片使用原生 `ElevatedCard` 和 16dp 圆角，List–Detail 中保持相同材质。左侧封面取 84–88dp 固定宽度，按内容动态取高 72–132dp，顶部与右侧文字列对齐。封面保持原图比例、完整显示，圆角 12dp。
- 右侧从上到下依次显示系列名、作品标题、元数据、标签。系列名与标题相隔 2–4dp。有链接时直接在系列名的 `Text` 上依次应用 4dp 圆角裁切和 `clickable`，保留文字行高；只有名称时显示静态文字。系列名为空、与标题相同或位于系列目录时省去该行。
- 元数据单行依次显示作者、字数、`YYYY-MM-DD` 日期。作者前用 `Person` 图标，字数前用 `TextFields`（TT）图标，两者均为 14–16dp 的 `onSurfaceVariant`。字数直接显示原始十进制数字，如「TT 1933」。窄栏优先省略作者名，给字数和日期留足空间。
- 标签紧跟元数据，每项原名与译名分隔清楚。胶囊左右内边距各 6dp、上下各 2–3dp，圆角 6–8dp，底色 `surfaceContainerHigh`，文字用单行 `labelSmall` / `onSurfaceVariant`。最多排两行，末尾的 `+N` 表示还有多少项标签。
- 稍后读队列的翻译模型、状态和错误信息紧跟标签，在封面右侧与作品标题对齐。多行文字在这一列内换行。作品简介留在小说详情页。
- 底栏紧接上方内容，左侧的「查看更多」打开元信息弹层，内含完整标签和简介。右侧横排稍后读、收藏及收藏数。阅读书签在窄栏折行时，与上一行的「查看更多」起始边对齐。未激活图标用素色 `onSurfaceVariant`。主页预览仅保留收藏操作，区块标题保留「查看全部」。稍后读队列在底栏右侧放置重试和删除操作。
- 整卡打开小说，点击系列链接、卡底入口或操作按钮时只执行对应操作。列表使用 `NovelGrid`，页头、状态项和分页操作跨列，列表底距沿用各页按 4.1 计算的 `contentPadding`。
- 小说详情和元数据弹层里的标签用 Tag 外形。
- **阅读器的正文就是这一页的「画面」，规则和作品详情相同：**
  - 正文直接铺在阅读器作用域主题的 `surface` 上（默认跟随系统，支持纸白 / 羊皮纸 / 护眼绿 / OLED 纯黑 5 套纸张主题），没有卡片，也没有圆角；读正文时控制栏收起，规则见下。
  - 作品封面、标签、统计、简介卡等完整元信息收敛至顶栏 `Info` 图标打开的 `NovelMetadataBottomSheet`（含封面、译文标题/简介透传与文本选中复制）；正文顶部仅保留极简卷首头（独立 `String` 键项：标题、译文态可选原文副标题、作者行与细分割线，高度不超过视口 25%），首屏主体直接呈现正文。
  - 正文从 `bodyLarge` 起；中文行高约为字号的 1.7–1.8 倍，支持粗体正文（`Medium` 字重，保留 `[b:]` 粗体强调区分）、智能首行缩进（跳过全角空格与常见对话引号）与两端对齐，正文列宽度上限见第 4 节。
- **阅读控制栏与底部阅读 Dock：** 顶栏和底部阅读 Dock 一起展开、一起收起。
  - 底部阅读 Dock 采用两层悬浮容器（宽屏上限 560dp，底边在导航栏上方 16dp）：上层为可拖动阅读进度滑块（拖动仅轻量预览百分比，松手后跳转并落盘）与连载上/下一章按钮；下层为 4 个高频阅读入口（目录、日夜主题快切、排版设置、评论）。
  - 进页时控制栏默认展开，3 秒无操作或**用户手指主动拖动正文**时自动收起（程序滚动如恢复进度、流式贴底、跳转不误触发收起）；任意滚动位置（含卷首头可见态与不足一屏的短篇）轻点正文或底部进度触发区均可展开或收起。操作控制栏或滑块时重置计时；打开任意弹层或离开本页时暂停计时，回来后重新计时。
  - 收起态下：未开启「沉浸状态栏」时，底部居中显示阅读进度胶囊（如「12%」），用 `full` 形状、等宽数字，翻译进行中不显示；开启「沉浸状态栏」时隐藏居中胶囊，改在页眉显示当前章节名/篇名、页脚显示进度、实时时间与移动端电量（点按页脚同样可展开控制栏）。
  - 经进度滑块、目录、`[jump:N]` 或拖动滚动条发生非连续跳转后，底部浮出「返回 X%」撤销胶囊，点按可回到原阅读行，10 秒或继续滚动后自动消失。
  - 顶栏标题展示单行省略的当前章节名或篇名；右侧精简为翻译（未翻译为普通态点击翻译；译完显示译文呈选中态，点击一键切换原文/译文；翻译中显示取消）、收藏（短按收藏/长按编辑标签）、作品信息与更多操作。顶栏在列表顶部用默认 `surface`，一离开顶部就换成 `surfaceContainer`。顶栏收起且未开启沉浸状态栏时，保留一条状态栏高度的 `surface` 遮罩。
  - 正文视口铺到屏幕底边，滚动时文字从底栏和手势条下面穿过。正文末尾在连载作品中展示「上一话 / 下一话」双导航卡，并预留 Dock 高度的底部留白。
- **行高的算法：** 行高 = 字号 × 1.75 + 用户行距，结果不低于字号。
  - 默认 16sp、行距 0 时为 28sp。
  - 用户设置里保存的「行距」仍是在基础行高上额外增减的 sp，默认 0，含义不变，所以老用户的设置不会跳变，设置页的「+N」显示也不变。
  - 算法只有一处：`NovelReaderBody.kt` 的 `novelReaderLineHeight()`。正文段落、翻译流式段落和段落布局缓存键（`ParagraphLayoutCacheKey`）都调用它。分页和阅读进度依赖段落布局，所以不要在别处另写行高。
- **宽屏正文列：** 视口超过 680dp 时，多出的宽度平分到列表左右的 `contentPadding`。
  - 680dp 是整列宽度，包含段落两侧各 16dp 的内边距。
  - 极简卷首头、正文段落与文末连载导航卡都在这一列里对齐。两侧露出阅读主题 `surface`。
  - 滚动区域仍然铺满视口，滚动条在屏幕右缘。
  - 进度缓存用的正文宽度和实际排版宽度共用同一个计算（`novelReaderContentWidthPx()`），两边必须一致，否则阅读位置恢复会失效。
- **阅读外观与更多操作拆分：**
  - 底部 Dock「排版」入口打开独立外观弹层（复用 `NovelReaderAppearanceControls`，与设置页独立「小说阅读设置」实时双向同步）：含恢复默认、5 套纸张主题、`A-`/滑块/`A+` 字号、`−`/滑块/`+` 行距、粗体正文、首行缩进、两端对齐、屏幕常亮与沉浸状态栏开关。
  - 顶栏「更多」打开 `NovelBottomSheetContent`，按三组排列（「查看原文/译文」已升级至顶栏翻译按钮切换，「流式翻译贴底跟随」归位 AI 翻译设置页）：
    1. 本篇：稍后读、Pixiv 云端书签、分享链接、导出 TXT。
    2. 翻译：术语表（Story Bible）、重新翻译（仅译完）、AI 翻译设置、删除翻译（仅译完或存在中断草稿，置于组末并以 `error` 警示色标红）。
    3. 隐藏或显示该小说：单独一组。
- **章节目录：** 底部 Dock 的目录按钮和作品信息弹层里的系列入口，都打开升级后的目录弹层（`NovelTocSheet`），不新开页面。
  - 同时支持本文 `[chapter:]` 章节列表与系列全话列表（兼具时以双 Tab 切换），单篇含 `[chapter:]` 章节时也开放目录入口；顶部附带 Pixiv 云端书签快捷跳转芯片。
  - 弹层沿用页面 `surface` 底色，只展开到全高，不停在半高。系列 Tab 保留头部、继续阅读卡、当前章节标记与自动定位；打开前先保存阅读进度，点文内章节直接锚点跳转，点系列章节先收起弹层再在本页切换。
  - 从作品卡、详情等阅读器以外的入口进入系列，仍然打开独立的系列页。
- **小说系列页：**
  - 列表第一项是 `InfoGroup` 头部，依次放系列名（`headlineSmall`）、简介、作者行和「N 章」、整宽追更按钮。头部从首帧起占住第一项，数据到达后原地展开，进入页面时停在顶部。
  - 头部的系列名可见时，顶栏标题留空。系列名滚出视口后，顶栏用 `fastEffectsSpec()` 淡入单行系列名，过长截断。
  - 有阅读记录时，头部下方放继续阅读卡。整卡可点，底色 `secondaryContainer`，文字和图标用 `onSecondaryContainer`。上方小标签写「继续阅读 · 12%」，下方用 `titleMedium` 显示章节名，最多两行，行尾一个素色播放图标。记录的章节被屏蔽或被过滤时不显示这张卡。
  - 章节全部被屏蔽规则或 R-18 设置过滤时，空状态写明原因，不只显示「这里还没有内容」。

### 9.5 设置与我的

- 设置首页用 `LargeFlexibleTopAppBar` 和 `exitUntilCollapsedScrollBehavior()`。二级设置页用标准 `TopAppBar`。顶栏 `IconButton` 传 `shapes = IconButtonDefaults.shapes()`。
- 设置项按 6.1 选择相连按钮组、菜单行或开关。外观页的配色风格和深色模式用相连按钮组，「显示」项用分段开关行。
- AI 翻译、网络代理和文件名格式用分段值行逐项编辑。文本项副标题显示格式化后的值，密钥脱敏。带说明的数值项副标题只留一句短说明，当前值用 `ListTrailingValue` 放行尾。AI 翻译设置按「连接、请求（两者通用） → 小说翻译 → 漫画翻译 / 漫画识别模型 → 数据与用量」清晰分组，避免把单一形态的选项混进通用分组；服务预设底部弹层的多项属性（模型数、鉴权提示、接口协议）用 `FlowRow` 排列独立 `MetaPill`，严禁以「·」拼接。本机或局域网接口的 API Key 编辑对话框中提供「允许空 API Key」复选框（`Checkbox`），在线服务不展示，是否免密由用户显式决定。
- 点值行打开编辑对话框。数值字段用数字键盘。字段说明和允许范围放在输入框下方，不放进列表副标题。
- 文件名格式的变量说明是一张不可点的信息卡，双栏列出变量和含义，不加图标。快捷插入 Chip、实时示例和「恢复默认」放在编辑对话框的输入框下方。Chip 插在光标处，有选区时替换选区。
- 下载管理的状态页签用通栏均分的 `PrimaryTabRow`，和首页一致。缩略图用 `shapes.medium`。列表尾距按 4.1 计算，末行停在手势条上方。
- 在对话框确认时校验。输入无效时标红并保留对话框，校验通过后立即保存该项。
- 「我的」页身份卡是 28dp 的纯平 `Surface`，底色 `surfaceContainer`。功能菜单用同色分段行。

### 9.6 其他页面

- 漫画章节卡和系列列表卡用 `ElevatedCard` 加 `workCardColors()`。详情中的系列信息块用纯平容器，评论入口用分段行。
- 漫画系列页的头部和顶栏标题同小说系列页：头部从首帧起占住第一项，头部的系列名可见时顶栏标题留空，滚出视口后淡入单行系列名，过长截断。
- **评论页：** 底部输入栏不透明，列表视口在输入栏顶边结束，内部尾距 16dp（见 4.1）。输入栏随键盘上移，输入框最多显示 4 行，超出部分在框内滚动。
- **举报页：**
  - 「举报原因」是一条单行分段行，行尾用 `ListTrailingDropdown` 的三角，显示当前原因或「请选择」。点按打开原因弹层，点选即收起。
  - 「详细说明」用 `OutlinedTextField`（`shapes.large`），撑满剩余高度，保底 120dp，右下角显示字数。
  - 「发送」按钮固定在键盘或导航栏上方，上方表单可滚动。提交期间按钮禁用，按钮内显示小尺寸加载指示器，宽度稳定。接口成功后提示并返回，失败时保留表单并提示错误，可再次提交。
- **登录页的 Token 和 Cookie 登录：** 顶栏只有返回按钮，不写标题。输入框最多显示 5 行，说明文字放在输入框下方，和输入框一起滚动。「登录」按钮整宽，固定在键盘或导航栏上方。
- 标签、筛选和页签按 6.1 选择。弹出菜单按 6.8 分组。
- 其他页面也遵循以下规则。
  - **一屏只有一个 `primary` 填充按钮。** 并列的次要操作（例如登录页的「注册」、空状态的「立即开启」）用 tonal。`FollowButton` 的未关注态例外。
  - **一组相关的设置或条目放进同一组分段列表**，不用 `Card` 加分隔线拼出分组。例如云屏蔽的配额单独一组，「添加屏蔽用户」和已屏蔽的用户是一组，「添加屏蔽标签」和已屏蔽的标签是一组。
  - **自绘行的禁用态**优先交给组件的 `enabled`。做不到时用 `outline` 色，不用透明度。
  - **操作结果提示**（例如「已导入 N 条」）用 `tertiary`，和下载中、新内容这类状态提示一致。
  - **自绘输入框**（如评论页底部输入栏）为空时显示占位提示，和输入文字同一字阶，颜色用 `onSurfaceVariant`，不改变输入框高度。
  - **页面里的小标题**（举报原因、云屏蔽分组标题）补 `heading()` 语义。只有图标的按钮补上可读的 `contentDescription`。
  - **文案：** 列表行副标题写成一句话，末尾不加句号。对话框正文、校验错误和多句说明照常带句号。中文与英文、数字之间加半角空格，中文标点两侧不加，如「AI 翻译设置」「Pixiv 账号」；日文不加。平行的入口用同一句式，如「屏蔽插画」「屏蔽评论」。Pixiv 的分级统一写作「R-18」「R-18G」，不写 R18。严禁在界面中用中点（`·`）拼接多项元信息、状态或属性（见 6.1）。
  - **有意保留的效果：** 用户主页头图上的模糊、渐变遮罩、状态栏渐变和白字标题，头像的 `surface` 描边与 `outlineVariant` 细环，热门标签封面上的渐变压字，液态玻璃导航，图片预览的黑底。这些是压在图片上的效果，文字颜色不随主题变化，不算违反第 5 节。

### 9.7 用户主页

- 头图铺到状态栏下。顶部叠一层从 `surface` 到透明的渐变，高度略大于状态栏。透明度在绘制时设置，保证状态栏图标在亮色或彩色头图上可读。亮暗模式使用同一个颜色角色。
- 返回和更多按钮沿用作品详情顶栏样式。用 `FilledTonalIconButton` 加 `IconButtonDefaults.shapes()`，底色用中性的 `surfaceContainerHigh`，图标用 `onSurfaceVariant`。
- 头像跨在头图底边。外圈用 3dp 的 `surface` 描边隔开头像与头图，头像图内侧加 0.5dp 的 `outlineVariant` 细环，纯白或纯黑底的头像在亮暗模式下都有完整边界。顶栏收起时，头像缩进顶栏，旁边显示昵称。
- `FollowButton` 放在头像行右侧、头图底边下方。顶栏收起时淡出。自己的主页不显示。
- 头像下方依次放昵称（含 Premium 标）、「已关注数」与「ID」同排、简介。整块 ID 区域可点按复制，带复制图标。简介最多 3 行，超出省略，点按打开「详细资料」弹层。
- 简介下方放分段功能卡，依次是「详细资料」「作者的漫画系列」「相似作者」。有简介、个人资料或工作环境任一项时显示「详细资料」，自己的主页也显示。入口用素色信息图标，行尾省略箭头。
- 个人资料和工作环境收在弹层里。插画作品、漫画、小说和收藏紧跟在分段功能卡下方，首屏可见作品。区块标题行尾的作品数或「查看全部」用文字按钮，省略箭头。
- 「详细资料」用 `ModalBottomSheet`，沿用默认底色。按「简介」「个人资料」「工作环境」分组，只显示有内容的组，组内可滚动。组标题沿用设置页的 `labelLarge` + `primary`，组间留 16dp。只读信息块与可点击的分段行都用 `surfaceContainerHigh`。打开时补充网页公开资料，标题行尾显示加载指示器。简介超过 8 行、只读行超过 3 行时先收起，简介下方放「展开 / 收起」文字按钮，只读行整行点按展开，高度和行尾箭头用 `motionScheme.defaultSpatialSpec()` 过渡。
- 简介里的网址、网站、Twitter 链接和 Pawoo 用 `primary` 高亮，点按外跳，链接行尾用 `OpenInNew`。ID 和账号行点按复制，行尾放复制图标。生日、地区、数位板、绘图软件等纯文本为只读。底部留白按 4.1 的底部弹层规则。
- 「更多」菜单中，未关注时「悄悄关注」单独一组。「屏蔽用户」和「举报用户」同组，「举报用户」进入通用举报页。自己的主页不显示这些项。

---

## 10. 评审清单

新页面或改动页面，提交前逐条确认：

- [ ] 一眼能看出这页的主角；作品画面没有被圆角、描边或常驻控件盖住。
- [ ] 小说卡使用原生 `ElevatedCard` 默认颜色，标签用 High。其他作品卡用 `workCardColors()`。两者都使用默认 1dp 阴影。页面分段容器用 `groupContainer`，无阴影。
- [ ] 圆角按第 2 节选取，用 `MaterialTheme.shapes.*`。带信息区的作品卡用 16dp，窄图网格用 12dp，分段行按组内位置取形状。
- [ ] Tag 和 FilterChip 外形能一眼分开。开关只用 `SettingSwitchRow`（不用 2 格按钮组冒充）；设置单选克制使用相连按钮组，不连续堆叠、不用于列表筛选、不在 320dp `1.3x` 或多语言下截断，其余改用带可选 `supportingText` 的 `SettingChoiceRow`。
- [ ] 菜单按操作分组，纯文字选择项左齐，对勾只出现在选中项行尾。行尾下拉的菜单从触发点下方右对齐弹出。
- [ ] 底部弹层用默认底色，操作行用分段样式，菜单组用 `sheetMenu`，单选点按即收起。
- [ ] 内容类型切换用默认主 FAB 色，回到顶部用辅助色，小说翻章收在底部悬浮工具栏，图片浮层保留中性色。
- [ ] 设置和功能菜单的站内跳转行省略箭头，外链行用 `OpenInNew`。
- [ ] 一屏最多一个 `primary` 填充按钮（`FollowButton` 的未关注态除外）。
- [ ] 没有十六进制色值，也没有 `.copy(alpha = …)`；自定义动画用 `motionScheme`。
- [ ] 小字对比度至少 4.5:1，图标和控件至少 3:1；按第 4 节核对 48dp 触控目标与小说卡内文字链接。
- [ ] 分别检查窄屏、600dp、840dp 和桌面宽度：宽屏展示的是更多内容，而不是被拉长的手机布局。
- [ ] 单列设置与表单按 640dp 上限居中。小说网格按实际栏宽增减列数，单卡最宽 440dp，窄栏保留字数、日期与横向操作区。
- [ ] 网格和缩略图行按最小尺寸自适应列数，不写死列数，也不给详情信息区加宽度上限。
- [ ] 区块标题带 `heading()` 语义。开关和菜单选择行整行可点。
- [ ] 长列表的单行删除用 Snackbar 撤销，不弹确认框。
- [ ] 滚动容器铺到屏幕底边，底部没有纯色边或遮罩；列表尾距按 4.1 从底部基线算，FAB 和列表用同一条基线。
- [ ] 在液态玻璃底栏、固定底栏和侧栏三种导航形态下，末项都完整停在悬浮控件或手势条上方。
- [ ] 键盘弹起或窗口变矮时，提交按钮仍可点，上方内容可以滚动。
- [ ] 列表副标题是一句话，末尾无句号；中英文之间有空格。
- [ ] 没有使用中点「·」拼接多项元信息、状态或属性；多项属性已拆分为独立 `MetaPill`（`FlowRow`）或独立行/列，且标签文案无「支持」「仅」等冗余前缀。
