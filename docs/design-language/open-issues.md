# 设计迁移：待定事项与遗留问题

这份清单记录 Expressive 迁移前两轮留下的问题，规范本身见 [design.md](design.md)。分四类：

- 需要拍板的设计决定
- 顺带发现的缺陷
- 还没做完的工作
- 还没验证的现象

处理完一条就从这里删掉；如果结论成了规则，写回 design.md 对应的章节。

---

## 1. 待确认的设计决定

### 1.1 热门标签保留封面卡片

- **现状：** 搜索页的热门标签沿用封面方块，一张代表作配「#原名」和译名，底部渐变压字。design.md §9.2 已经按现状写入。
- **待定：** 当初的迁移计划是把热门标签改成 Tag。改成 Tag 会丢掉封面，第二轮因此保留了原样，需要确认是否接受。

### 1.2 收藏标签改用 `TagItem` 带来的新行为

- **现状：** 搜索页顶部的收藏标签从 `SuggestionChip` 换成了 `TagItem`，外观和详情页标签一致。
- **待定：** `TagItem` 自带长按菜单（屏蔽、收藏、复制），也会显示译名，这些是原来没有的行为。两种处理：
  - 接受新行为。
  - 给 `TagItem` 加一个只有点击的变体，供这里使用。

### 1.3 没有动态取色时的默认主题

- **现状：** 默认主题是 `ThemeColor.DYNAMIC`。iOS 和桌面没有动态取色，`AppearanceSettings.resolve()` 会退回 `ResolvedThemeColor.Baseline`，也就是 M3 的基线紫色。
- **问题：** DESIGN.md 写的种子色是 `#00B4FF`（对应 `ThemeColor.SKY`），所以 iOS 和桌面的新用户看到的颜色和设计稿不一致。
- **待定：** 没有动态取色时，是否改为退回 `SKY`。已经手动选过颜色的用户不受影响。

### 1.4 他人主页的缩略图固定 3 列

- **现状：** `IllustWidgetLayout` 按固定的 `SPAN_COUNT` 排列，最多 6 张。宽屏上只是把每张图放大。
- **待定：** 是否改成按宽度自适应列数，和作品详情的作者作品行一样用 `IllustGridDefaults.userWorkCells()`。要一起定最多显示几张。

### 1.5 `UserPreviewCard` 的容器层级

- **现状：** 用户预览卡（头像加作品预览）用的是作品卡层级：`workCardContainer` 加 1dp 阴影。它用在关注列表、社区用户列表和 `PagedUserList`。
- **待定：** 按作品卡处理，还是按分组容器（`groupContainer`）处理。改动会同时影响上面几个页面。

### 1.6 评论区的触控尺寸

- **现状：** 评论头像是 40dp（`CommentItem.kt` 的 `CommentAvatarSize`），表情面板用 `GridCells.Adaptive(40.dp)`，都不到 48dp 的最小触控尺寸。
- **待定：** 是否放大到 48dp，或者只扩大点击热区、保持视觉尺寸不变。放大会让评论排版变松。

### 1.7 小说系列链接的点击区域

- **现状：** `ProfileNovelPreviewItem` 里的系列标题是一行可点击的文字，热区只有文字那么高。
- **待定：** 扩大热区会推高卡片，还要和整张卡的点击区分开，需要先定交互。

### 1.8 登录表单在宽屏上不限宽

- **现状：** `LoginOptionContent` 的按钮都是 `fillMaxWidth()`，平板和桌面上会横向拉满。
- **待定：** 是否给表单列加最大宽度并居中，具体宽度也要定。

---

## 2. 顺带发现的缺陷

这几条都不是迁移引起的，下面的结论来自读代码，没有在设备上复现。

### 2.1 举报页选完原因后一直显示加载

- `ReportCommentViewModel.selectTopic()` 用 `ReportCommentState(selectedTopicId = …)` 整个替换了状态，`topicList` 被清空。
- 页面用 `state.topicList.isEmpty()` 判断是否在加载，所以选完原因后会回到加载指示器，表单再也不出现。
- 原因列表拉取失败时也没有错误状态，同样会一直停在加载。

### 2.2 举报提交不等结果

- 提交按钮一点就提示「举报成功」并返回上一页。
- `submitReport()` 在后台协程里发请求，失败时用户也看到成功。

### 2.3 Android 配置变更后深链重复导航

- `Navigation3MainGraph.android.kt` 的 `HandleDeeplink` 用 `LaunchedEffect(intent)` 处理深链。
- `intent` 存在 `SplashViewModel` 里，配置变更（例如切换深浅色）后不会被清掉。界面重建时这个效果会再触发一次，同一页面被重复压入返回栈。

---

## 3. 没做完的工作

- **小说阅读器的宽屏常驻目录：** 目录目前是独立的系列页（`NovelSeriesScreen`），要先拆成可以嵌进阅读器的组件，才能在宽屏做常驻侧栏。design.md §9.4 已经注明暂未做。
- **关注列表和用户搜索结果没有首次加载占位：** 这两处用的是用户卡，`ContentPlaceholders.kt` 里还没有对应形状的占位。
- **剩余的旧式转圈：** 下面几处按 design.md §6.7 属于长过程，保留了 `CircularWavyProgressIndicator`：
  - `NovelScreen` 的正文加载
  - `NovelReaderBody` 的翻译中
  - `PictureScreen` 的两处
  - `IllustGrid` 的分页加载

  `MigrationSplash.kt` 还在用 `CircularProgressIndicator`，规范不再允许，可以换成 `CircularWavyProgressIndicator`。

---

## 4. 没验证的现象

- **iOS 作品详情页：** 第二轮没有截图核对。
- **平板阅读进度回跳：** 在平板上手动拖宽分隔条后第一次重建，阅读进度从约 13% 跳回约 8%。第二轮改过正文宽度的计算（`novelReaderContentWidthPx()`），需要和改动前的版本对比，才能确认是不是这次引入的。
- **平板阅读器顶部：** 截图里第一行正文压在状态栏图标下面，原因没查，可能是旧问题。
