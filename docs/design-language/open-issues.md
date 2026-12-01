# 设计迁移：待定事项与遗留问题

这份清单记录 Expressive 迁移留下的问题，规范本身见 [design.md](design.md)。分四类：

- 需要拍板的设计决定
- 顺带发现的缺陷
- 还没做完的工作
- 还没验证的现象

处理完一条就从这里删掉；如果结论成了规则，写回 design.md 对应的章节。

---

## 1. 待确认的设计决定

### 1.2 收藏标签改用 `TagItem` 带来的新行为

- **现状：** 搜索页顶部的收藏标签从 `SuggestionChip` 换成了 `TagItem`，外观和详情页标签一致。
- **待定：** `TagItem` 自带长按菜单（屏蔽、收藏、复制），也会显示译名，这些是原来没有的行为。两种处理：
  - 接受新行为。
  - 给 `TagItem` 加一个只有点击的变体，供这里使用。

### 1.3 没有动态取色时的默认主题

- **现状：** 默认主题是 `ThemeColor.DYNAMIC`。iOS 和桌面没有动态取色，`AppearanceSettings.resolve()` 会退回 `ResolvedThemeColor.Baseline`，也就是 M3 的基线紫色。
- **问题：** DESIGN.md 写的种子色是 `#00B4FF`（对应 `ThemeColor.SKY`），所以 iOS 和桌面的新用户看到的颜色和设计稿不一致。
- **待定：** 没有动态取色时，是否改为退回 `SKY`。已经手动选过颜色的用户不受影响。

### 1.5 `UserPreviewCard` 的容器层级

- **现状：** 用户预览卡（头像加作品预览）用的是作品卡层级：`ElevatedCard` 加 `workCardColors()`（`surfaceContainerHigh`）和 1dp 阴影。它用在关注列表、社区用户列表和 `PagedUserList`。
- **待定：** 按作品卡处理，还是按分组容器（`groupContainer`）处理。改动会同时影响上面几个页面。

### 1.10 行尾箭头

- **现状：** 云屏蔽的「添加标签 / 添加用户」、通知列表、他人主页身份卡、漫画系列卡的行尾还带着箭头图标。
- **问题：** design.md §6.3 的设置行不加箭头，Android 的列表惯例也不用箭头表示「可进入」。前两轮评审时这几处被保留了下来，没有明确结论。
- **待定：** 统一去掉，还是把「跳到另一页的行」作为例外写进规范。

---

## 2. 顺带发现的缺陷

这几条都不是迁移引起的，下面的结论来自读代码，没有在设备上复现。

### 2.1 举报页选完原因后一直显示加载

- `ReportCommentViewModel.selectTopic()` 用 `ReportCommentState(selectedTopicId = …)` 整个替换了状态，`topicList` 被清空。
- 页面用 `state.topicList.isEmpty()` 判断是否在加载，所以选完原因后会回到加载指示器，表单再也不出现。
- 原因列表拉取失败时也没有错误状态，同样会一直停在加载。

---

## 3. 没做完的工作

- **小说阅读器的宽屏常驻目录：** 目录目前是独立的系列页（`NovelSeriesScreen`），要先拆成可以嵌进阅读器的组件，才能在宽屏做常驻侧栏。design.md §9.4 已经注明暂未做。
- **保留的波浪转圈：** 下面几处按 design.md §6.7 属于长过程，用的是 `CircularWavyProgressIndicator`，不算遗留，列在这里是为了评审时不再重复排查：
  - `NovelScreen` 的正文加载
  - `NovelReaderBody` 的翻译中
  - `PictureScreen` 的两处
  - `IllustGrid` 的分页加载
  - `MigrationSplash` 的数据迁移

---

## 4. 没验证的现象

- **iOS 作品详情页：** 第二轮没有截图核对。
- **平板阅读进度回跳：** 在平板上手动拖宽分隔条后第一次重建，阅读进度从约 13% 跳回约 8%。第二轮改过正文宽度的计算（`novelReaderContentWidthPx()`），需要和改动前的版本对比，才能确认是不是这次引入的。
- **平板阅读器顶部：** 截图里第一行正文压在状态栏图标下面，原因没查，可能是旧问题。
