# 全局插画多选批量下载（#197）与下载管理按作品聚合设计

> 状态：评审修订版设计稿（已按代码核验与评审结论收口，本次不改业务代码）。
> 来源：
> - issue [darriousliu/PiPixiv#197](https://github.com/darriousliu/PiPixiv/issues/197)（作者作品总页多选/全选下载）及范围扩展：为所有独立插画网格/瀑布流页面统一提供多选态与悬浮批量下载能力；
> - 前置需求：下载管理页将同一作品的多张下载记录聚合展示，避免几十页漫画撑爆列表。
>
> 文中「现状」均基于当前工作区代码核实（含 `develop` `442f329f` 及本分支已落地的「并行下载数量 1~6、默认 2、动态限流」改动）。实施前如代码继续演进，以实际代码为准。

---

## 0. 背景与方案总评

### 0.1 为什么先做「下载管理按作品聚合」

当前下载管理页把 `download` 表的一行直接渲染成一张列表卡片。一旦接入多选批量下载，用户勾选 10 部漫画很容易一次性入队 200+ 张图片，下载列表会被同一作品的几十条重复标题卡片迅速刷屏，既找不到其他作品，也无法一键重试或删除整部作品。因此「按 `illustId` 聚合下载记录」是批量下载上线前的必要前置项。

### 0.2 扩展方案评估：覆盖 `SquareIllustItem` / `RectangleIllustItem` 的边界与隔离

结论：**采用「宿主管理控制器与悬浮条 + 仅在插画网格分支显式注入 `Local`」的模式，严禁整页无差别注入。**

全项目核实到生产代码中直接调用 `SquareIllustItem` / `RectangleIllustItem` 的入口及上层页面归类如下（含 `IllustGrid.kt` / `PagedIllustGrid.kt` 封装点）：

| 分层 | 具体页面 / 组件 | 底层卡片 | 首期是否接入多选 | 原因 |
|---|---|---|---|---|
| **A. 独立作品列表页（7 处，首期接入）** | `ArtworkScreen`（作者作品总页：插画/漫画） | `illustGrid` → `SquareIllustItem` | **是（主场景 #197）** | 全页为同一作者作品流，额外在 `CollectionTopAppBar` 提供显式多选入口 |
| | `HomeScreen` / `RecommendGrid`（首页推荐） | `RectangleIllustItem` | **是** | 浏览推荐时随手长按挑图打包下载 |
| | `RankingScreen`（排行榜） | `illustGrid` → `RectangleIllustItem` | **是** | 榜单批量收图高频场景 |
| | `LatestScreen`（`TrendingPage` 关注新作 / `CollectionPage` 收藏） | `RectangleIllustItem` | **仅插画网格分支** | 同页还包含 `FollowingPage`（用户 3 图预览），必须按分支隔离 |
| | `SearchResultsScreen`（搜索结果：方图/原比例/ID 单卡） | `PagedIllustGrid` / `illustGrid` / `RectangleIllustItem` | **仅插画与 ID 作品分支** | 同页还包含 `PagedUserList`（用户 3 图预览），必须按分支隔离 |
| | `CollectionScreen`（个人/他人收藏） | `illustGrid` → `SquareIllustItem` | **是** | 收藏夹批量备份到本地 |
| | `HistoryScreen`（本地/云端浏览历史） | `illustGrid` → `SquareIllustItem` | **是** | 回顾历史作品批量下载 |
| **B. 复合预览页（1 处，首期不接入）** | `ProfileDetailScreen` / `IllustWidget`（画师主页 2 行预览区） | `SquareIllustItem` | **否（首期不接）** | 仅展示 2 行预览且收藏区混含其他作者作品，页内已有「全部」入口直达 `ArtworkScreen` |
| **C. 嵌入式次级缩略图（3 处，明确排除）** | `PictureScreen` / `DetailWorkItem`（作者其他作品条 + 相关作品） | `SquareIllustItem` | **否** | 页面已有底部悬浮 `ArtworkActionToolbar`，叠加第二个悬浮下载条会严重冲突 |
| | `FollowingScreen` / `FollowingPage` & `PagedUserList`（用户列表卡片内的 3 张小预览图） | `SquareIllustItem` | **否** | 缩略图很小且跨不同画师，视觉过碎；所在父页必须显式提供 `null` 阻断继承 |

**核心收益**：

- `SquareIllustItem` 和 `RectangleIllustItem` 底层全部收口到同一个私有实现 `IllustItem` → `IllustFrame`（`common/ui/.../illust/IllustItem.kt`）；
- 通过 `LocalIllustBatchSelectionController` 只在活跃的插画网格/单卡分支注入，卡片仅改一处即可统一支持多选态，未注入分支零开销、绝不误伤用户 3 图预览卡；
- 多选控制统一收进**底部悬浮批量下载条**（基于 `HorizontalFloatingToolbar`），替换原有底部 FAB 组 / 搜索页冲突底栏，仅在 `ArtworkScreen` 顶栏额外加显式入口。

### 不在范围内

- 小说批量下载（项目尚无小说下载能力）。
- 自动无限翻页拉取画师全部未加载作品再全量下载（防 Pixiv 429 限流与队列过载，留作后续独立需求）。
- 打包导出为 ZIP 压缩包。
- 画师主页 2 行预览、详情页相关作品、用户卡片内 3 格预览图的多选。

---

## 1. 关键决策（含原待定项收口）

| # | 决策 | 原因 |
|---|---|---|
| 1 | **下载聚合不改数据库表结构（Schema 零变更，版本号不变）** | `download` 表主键已是 `(illustId, index)`，天然支持按 `illustId` 聚合；保留一页一行粒度是单页重试、删除及各平台任务键的硬依赖，也不影响 `AppDatabaseBackup` 现有备份恢复 |
| 2 | **`DownloadViewModel` 单路订阅全量流 + 后台分组一次再 `combine` 筛选；「下载中」与「失败」Tab 允许重叠** | 既修掉 `PENDING(0)` 在「下载中」Tab 不可见的现存问题，又避免「部分页失败 + 其余页进行中」的作品在两个 Tab 间归属打架（`下载中`=`activeCount > 0`，`失败`=`failedCount > 0`，`已完成`=全成功）；切 Tab 不重复查库 |
| 3 | **多页汇总卡采用「整行/箭头展开收起 + 点击封面进详情」与 `LazyColumn` 虚拟化子项** | 几十页漫画折叠时只占 1 行，展开时扁平化为虚拟化子项；点击区域无歧义；严格遵守设计语言，**禁用中点 `·` 拼接多项状态**，改用独立行或 `FlowRow` + 只读 `MetaPill` |
| 4 | **`IllustBatchSelectionHost` 与 `Local` 作用域分离，仅在插画网格分支提供 `Local`** | 避免 `LatestScreen`（含 `FollowingPage`）和 `SearchResultsScreen`（含 `PagedUserList`）整页注入导致用户卡片内 3 格缩略图被误开启多选 |
| 5 | **多选态替换整组底部 FAB / 搜索页底栏冲突区，且多选单击移除 1000ms 防连点节流** | 首页/收藏/历史存在双 FAB、搜索页使用 `bottomBar`，只隐藏回顶按钮必重叠；去掉多选态 1s 节流才能流畅连点勾选 |
| 6 | **全选只读取当前已加载快照并实时查 `BlockingRepositoryV2` 过滤屏蔽项；提交前冻结不可变请求列表** | 禁止遍历 `paging[index]` 触发预取；卡片级屏蔽覆盖不到离屏作品，必须查仓库过滤；提交前冻结快照避免 `exit()` 清空选中态后异步读到空集合 |
| 7 | **批量入队下沉到 `DownloadManager.enqueueIllusts`，前置单次三端权限检查，内部抽取免锁/免权限单页辅助并由单次 Toast 汇总** | 防 Kotlin `Mutex` 不可重入死锁、避免为每页挂全表流监听、避免 iOS 拒权后白下几十张才在保存阶段静默失败 |
| 8 | **顶栏多选按钮仅放 `ArtworkScreen`；超 50 项弹确认框且含动图时提供「跳过动图」勾选项** | 避免挤压收藏/首页/搜索顶栏空间；默认包含动图按 1 个 GIF 计数，大批量时允许用户一键排除转码耗时的动图 |

---

## 2. 现状（已核实）

### 2.1 下载数据库、并发控制与管理页现状

- **表结构**：`DownloadEntity`（`common/datasource-local/.../entity/DownloadEntity.kt:34-57`）表名 `download`，联合主键 `(illustId, index)`，共 13 列：`illustId, index, title, userId, userName, thumbnailUrl, originalUrl, subFolder, status(0..3), progress, filePath, fileUri, createTime`。
- **备份兼容性**：`AppDatabaseBackup.kt:154-174, 271-276` 按必需列投影查询与恢复 `download` 表；保持表结构不变即可零迁移兼容历史备份。
- **DAO 现状**：`DownloadDao.kt:13-57`（及 `StartupGlobalDaos.kt:25-56`）已有 `insert`、`insertAll`、`update`、`updateProgress`、`updateActiveAttempt`、`delete`、`deleteAll`、`getAllDownloads`、`getDownloadsByStatus`、`getDownload`，尚无按 `illustId` 查询/删除以及 iOS 限量取最早 `PENDING` 的查询。新增 DAO 方法需同步更新 `JvmDownloadStrategyTest.kt` 中的 `InMemoryDownloadDao`。
- **并发与平台现状（已同步当前工作区）**：
  - 设备级设置 `UserPreference.maxConcurrentDownloads`（`DevicePreference`）已支持 **`1..6` 动态可配、默认 `2`**；
  - Android（`DownloadWorker`）与 Desktop（`JvmDownloadStrategy`）共用动态 `DownloadConcurrencyLimiter`（动图转码串行 `1`）；iOS（`IosDownloadStrategy`）按 `attempts + legacyDownloads` 限流从 Room 拉起 `PENDING` 任务并在设置变更时重调度；
  - **两处待顺手补齐的平台缺口**：
    1. `IosDownloadStrategy.kt` 目前进度回调逐分片 `runBlocking` 写 Room，尚未接入 `DownloadProgressThrottle`（250ms + 2%），批量下载时写库频率过高；且 `IosDownloadStrategy.prepareDownload()` 仅重连会话，真正申请相册权限拖到 `IosPhotoUtil.swift:15-27` 保存阶段，若用户已拒绝授权会在下载完成后静默全部失败；
    2. `DownloadWorker.kt` 启动态仍用整行 `update(entity)`、分片进度用无条件 `updateProgress`，顺手统一改为已有的 `updateActiveAttempt` 条件更新可防止旧任务脏写。
- **筛选与列表现状**：
  - `DownloadViewModel.kt:28-41` 切 Tab 时 `flatMapLatest` 切换 `getAllDownloads()` / `getDownloadsByStatus(status)`，首载初始值为 `null`；
  - `DownloadScreen.kt:171-177` 的「下载中」Tab 传入 `DownloadStatus.RUNNING.value`（`1`），因此 `DownloadStatus.PENDING`（`0`）的排队记录在「下载中」Tab 中不可见；
  - `DownloadScreen.kt:226-256` 直接按整表 `List<DownloadEntity>` 渲染 `DownloadItem`，未按 `illustId` 分组且未展示页码。

### 2.2 插画卡片与页面分布现状

- **统一收口与手势**：`SquareIllustItem`（`IllustItem.kt:85`）和 `RectangleIllustItem`（`:112`）均委托给私有 `IllustItem`（`:138`）→ `IllustFrame`（`:193`）。卡片主体当前使用 `Modifier.throttleClick(onClick = onOpen)`（`:246, 254`，带 **1000ms 节流**且无修饰键信息）；右下角 `IllustBookmarkButton`（`:325-337`）已有 `onLongClick` 编辑收藏。
- **屏蔽机制**：`IllustItem.kt:151-153` 逐卡订阅 `BlockingRepositoryV2`；离屏卡片尚未组合，全选时必须直接查询 `BlockingRepositoryV2`。
- **底部悬浮控件差异**：`ArtworkScreen` 只有单个 `BackToTopButton`；`HomeScreen`、`CollectionScreen`、`HistoryScreen` 存在「内容类型切换 + 回顶」双 FAB（`HistoryScreen` 还叠加 IME 避让）；`SearchResultsScreen` 使用 `Scaffold.bottomBar` 承载翻页条、热门提示与回顶按钮。
- **返回与快捷键**：`Navigation3MainGraph` 已把桌面 `Esc` 路由给返回分发器；分栏场景通过 `PaneInputState` 区分输入焦点归属（`activeDetailRoot` 仅用于高亮）。
- **图标资源**：`common/icons` 已有 `Icons.Rounded.SelectAll` 与 `Icons.Rounded.Deselect`，尚无 `Icons.Rounded.Checklist`（顶栏入口可直接复用 `SelectAll` 或在 `:common:icons` 新增图标）。
- **原图与动图数据**：`CommonResp.kt` 中 `pageCount` 默认 `0`、`metaPages`/`originalImageURL` 可空，部分受限/失效作品原图 URL 为空（`PictureViewModel` 已做判空跳过）；普通插画与多页漫画无需补拉详情接口，仅 `Type.Ugoira` 需按 ID 调 `PixivRepository.getUgoiraMetadata(illust.id)`；当前 `DownloadManager` 查重依赖 `PictureType.fromMimeType(url)`，因不含 `.zip`，动图无法命中已下载跳过。

---

## 3. 设计（Part A）：前置需求 — 下载管理按作品聚合

### 3.1 数据库、仓库与平台补齐（Schema 零变更）

**不修改 `DownloadEntity` 表结构，不升级数据库版本，不改动 `AppDatabaseBackup`。**

1. **`DownloadDao` & `StartupDownloadDao`**（同步更新 `JvmDownloadStrategyTest` 的 `InMemoryDownloadDao`）：
   ```kotlin
   @Query("SELECT * FROM download WHERE illustId = :illustId ORDER BY `index` ASC")
   suspend fun getDownloadsByIllustId(illustId: Long): List<DownloadEntity>

   @Query("DELETE FROM download WHERE illustId = :illustId")
   suspend fun deleteByIllustId(illustId: Long)

   // 供 iOS 调度队列按入队先后限量拉取，避免每次完成把全部 PENDING 拉入内存排序
   @Query("SELECT * FROM download WHERE status = :status ORDER BY createTime ASC, illustId ASC, `index` ASC LIMIT :limit")
   suspend fun getDownloadsByStatusLimited(status: Int, limit: Int): List<DownloadEntity>
   ```
2. **`DownloadManager` 锁协议与作品级批量操作**：
   - **明确锁边界（防 `Mutex` 不可重入死锁）**：Kotlin `Mutex` 不可重入。权限检查（`prepareDownload()`）与网络调用（动图元数据）一律放在 `downloadChanges` 锁外；抽取免权限且不加外层锁的内部提交辅助 `enqueueSinglePageLocked(...)`，返回明确结果枚举：
     ```kotlin
     internal enum class SingleDownloadEnqueueOutcome {
         ENQUEUED,
         SKIPPED_ALREADY_DOWNLOADED,
         FAILED,
     }
     ```
     单页 `enqueueDownload`、组重试与整批 `enqueueIllusts` 均复用该内部辅助，批量路径不创建每页的 `getDownloadState` 全表流监听器。
   - **`deleteDownloadsByIllust(illustId: Long)`**：
     - 明确语义：**仅移除下载记录并停止进行中任务，不删除用户已保存到相册/目录的本地文件**；
     - 在 `downloadChanges` 锁内先查出该作品全部记录并调用 `downloadDao.deleteByIllustId(illustId)`，再对各页执行 `downloadStrategy.cancel(illustId, index)`（先删库再取消，确保 iOS 取消 P1 触发补位调度时不会把待删的 P2 拉起来）；
     - **监听收敛修复**：同步将 `JvmDownloadStrategy.getDownloadState` 与 `IosDownloadStrategy.getDownloadState` 在记录缺失时由 `DownloadState.UNKNOWN` 改为 `DownloadState.FAILED`，避免详情页分享/复制触发的单页监听在删组后协程残留，并在下次重下同一页时误弹分享或覆盖剪贴板。
   - **`retryFailedDownloadsByIllust(illustId: Long)`**：
     - 锁外前置一次 `downloadStrategy.prepareDownload()`；
     - 锁内查出该作品所有 `status == FAILED` 的记录，逐条走内部免权限提交逻辑重新入队（不影响已 `SUCCESS` 页）。
   - **已有文件查重修复**：当 `originalUrl.endsWith(".zip")` 时按 `PictureType.GIF` 判定本地文件是否存在，使已下载的动图也能正确跳过重复下载。
3. **两处顺手加固**：
   - **iOS**：在 `IosDownloadStrategy` 接入 `DownloadProgressThrottle`（按尝试节流 250ms + 2%，始终放行首次与完成态），减少批量下载写库风暴；在 `IosDownloadStrategy.prepareDownload()` 接入相册权限前置检查（Swift 桥接 `PHPhotoLibrary` 授权，拒绝时提示一次并返回 `false`），避免用户已拒权时白下几十张图最后静默全败；
   - **Android**：`DownloadWorker` 启动态、两处进度更新（分片进度与最终 `1f` 完成进度）及图片/GIF 成功写库统一改用 `downloadDao.updateActiveAttempt(...)` 条件更新，并在启动与成功写库后检查影响行数（返回 `0` 时立即中止且不上报 `DownloadSucceeded` 埋点），对齐 `docs/engineering-guardrails.md` §2.3。

### 3.2 聚合模型与筛选规则

在 `feature/setting/.../download/` 新增纯数据模型 `DownloadWorkGroup` 与纯函数 `groupAndFilterDownloads(downloads, filterStatus)`：

```kotlin
enum class DownloadGroupStatus {
    RUNNING,        // 组内存在 RUNNING 或 PENDING 项（展示时优先体现进行中/排队态）
    PARTIAL_FAILED, // 无进行中/排队项，同时存在 SUCCESS 与 FAILED 项
    FAILED,         // 无进行中/排队项，全部为 FAILED 项
    COMPLETED,      // 全部为 SUCCESS 项
}

@Immutable
data class DownloadWorkGroup(
    val illustId: Long,
    val title: String,
    val userId: Long,
    val userName: String,
    val coverThumbnailUrl: String, // 取组内最小 index 项的 thumbnailUrl
    val latestCreateTime: Long,    // 取组内 maxOf { createTime }，用于分组降序排列
    val items: ImmutableList<DownloadEntity>, // 按 index ASC 排序
    val status: DownloadGroupStatus,
    val completedCount: Int,
    val failedCount: Int,
    val activeCount: Int,          // runningCount + pendingCount
    val aggregateProgress: Float,  // items 均权进度：SUCCESS=1f, RUNNING=progress, 其余=0f
)
```

- **单路流与首载态**：`DownloadViewModel` 仅订阅一次 `downloadManager.getAllDownloads()`，保留首载初始值 `null`（`ContentLoadingState`）与 `WhileSubscribed(2_000)`，在 `Dispatchers.Default` 将原始列表按 `illustId` 分组一次，再与 `filterStatus` 做 `combine` 过滤——切换 Tab 零重新查库。
- **稳定排序**：分组按 `latestCreateTime DESC`，同毫秒时按 `illustId DESC` 稳定兜底；组内单页按 `index ASC`（P1, P2, P3…）升序。
- **筛选 Tab 规则（修复进行中 + 部分失败重叠冲突）**：
  - `全部`：展示所有分组；
  - `已完成`：`group.status == COMPLETED`（全部已入队页均成功）；
  - `失败`：`group.failedCount > 0`（**允许与「下载中」重叠**——即便该作品还有其他页正在下载，只要已有失败页即在「失败」Tab 可见并可一键重试失败页）；
  - `下载中`：`group.activeCount > 0`（同时包含 `RUNNING` 和 `PENDING` 排队项，修复排队任务消失的问题）。

### 3.3 下载管理页 UI 与交互设计

沿用 `DownloadScreen.kt` 现有 `720.dp` 居中布局与 `SegmentedListItem` 视觉规范（兼容 `DownloadAdaptiveLayoutTest` 对齐断言），严格遵守 [docs/design-language/design.md](../../docs/design-language/design.md)：

#### 1) 单条记录作品（`group.items.size == 1`）

沿用现有 `DownloadItem` 紧凑形态：80dp 封面 + 标题 + 作者 + 状态/进度 + 重试/删除按钮，整行点击跳转详情页。
- **稀疏页码兼容**：若用户在详情页只单独下载了第 8 页（即单条记录但 `entity.index > 0`），**不要按单页作品省略页码**，在元数据区用独立 `MetaPill` 展示真实页码（如「第 8 页」）。

#### 2) 多页作品折叠态（`group.items.size > 1`）

折叠后高度接近单页卡片，几十张图片只占列表 **1 行**：

- **交互分工（已收口）**：**点击卡片整行或右侧展开箭头切换展开/收起；仅点击左侧 80dp 封面跳转作品详情页**（封面补可读 `contentDescription`），避免摘要区与导航点击冲突。
- **左侧封面**：`80.dp` 缩略图，左上角叠加紧凑只读 `MetaPill` 显示已入队页数（如 `Icons.Rounded.FileCopy` + `24`）。
- **中间信息（严禁中点 `·` 拼接）**：
  - 标题（单行省略）、作者名（次要色）；
  - 聚合进度与状态区（`tabularNumbers`）：
    - `RUNNING`：`LinearWavyProgressIndicator(progress = { group.aggregateProgress })`，下方用 `FlowRow` 排列独立只读 `MetaPill`（例如 `已完成 12/36`，若有失败页再跟一枚 `error` 语义胶囊 `1 页失败`）；
    - `COMPLETED`：勾选图标 + 文案「已完成」配独立 `MetaPill`「共 36 页」；
    - `PARTIAL_FAILED`：错误图标 + `FlowRow` 排列「已完成 34/36」与「2 页失败」独立 `MetaPill`；
    - `FAILED`：错误图标 + 文案「下载失败」配「共 36 页」。
- **右侧动作区（兼顾 `320dp` 窄屏与 `1.5×` 大字体）**：
  - 默认行尾仅保留主操作「展开/收起」图标按钮（`Icons.Rounded.ExpandMore`，`motionScheme.fastSpatialSpec()` 旋转 `0° ↔ 180°`）+ 一个「更多」图标按钮（打开单组 `DropdownMenuPopup` 收纳「重试全部失败页」「查看作品」「删除整组」）；
  - 在 `320dp` 窄屏下将这两个图标按钮改为**纵排 `Column`**（相对横排可多释放约 `48.dp` 中间文字宽度，避免 `1.5×` 大字体下单行 `MetaPill` 截断「已完成 12/36」）；中等及宽屏保持横排，空间充裕时可按需展开快捷按钮；
  - 「删除整组」弹确认弹窗（「确定删除该作品的全部 %1$d 条下载记录？已保存的本地文件不会被删除」）；单页删除保持与现有页面一致的直接删除。

#### 3) 多页作品展开态（`LazyColumn` 虚拟化惰性子项）

页面维护 `expandedIllustIds: Set<Long>`（`rememberSaveable`；当某作品被删空或收缩回 1 条记录时自动清理其 ID）。展开时直接扁平展开为 `LazyColumn` 的独立虚拟化条目（均居中限宽 `720.dp`，并设稳定 `key` 与 `contentType`）：

- **组内分段圆角与组间间距**：
  - `ListItemDefaults.SegmentedGap` **仅用于展开分组内部相邻项之间**；不同作品分组之间的间距按 [docs/design-language/design.md](../../docs/design-language/design.md) 规范取值：窄屏（`<600dp`）`8.dp`，中等及宽屏（`≥600dp`）`16.dp`；
  - 折叠分组按独立 `0/1`（外侧全 `16.dp` 圆角）渲染；
  - 展开分组按「组头 + 可选子筛选条 + 全部可见子页」构成一组连续分段：`segmentedShapes(itemIndexInGroup, visibleCountInGroup)`（组头顶部大圆角/底部小圆角，中间子页小圆角，最后一条子页底部大圆角），组内子项使用 `groupInset` 或轻微左缩进形成父子层级。
- **可选子筛选条**：仅当组内同时存在失败页与成功页、且总页数 `> 6` 时显示一对 `PillFilterChip`（「全部页」/「仅看失败页 (%1$d)」）。在「失败」Tab 下展开部分失败作品时默认选中「仅看失败页」（且仅在页数 `> 6` 或保证始终可切回「全部页」时生效，避免 ≤ 6 页陷入无法恢复全部页的隐藏筛选态）。
- **逐页子项**：`key = "page_${entity.illustId}_${entity.index}"`，紧凑行高（左 `40.dp` 缩略图 + 「第 %1$d 页」标题 + 单页状态/进度条 + 单页重试/删除按钮）。

---

## 4. 设计（Part B）：全局插画多选态与悬浮批量下载（#197）

### 4.1 架构设计：`IllustBatchSelectionHost` + 最小作用域 `Local` 注入

在 `common/ui/src/commonMain/kotlin/com/mrl/pixiv/common/compose/ui/illust/` 按职责拆分为独立文件（避免单体 Composable 膨胀）：

1. **`IllustBatchSelectionController`**（`@Stable`）：
   - **状态**：
     - `isActive: Boolean`；
     - `selectedIllusts: SnapshotStateMap<Long, Illust>`（记录已选作品快照，支持滚动后不丢对象）；
     - `lastInteractedId: Long?`（桌面 `Shift + 点击` 区间连选锚点）；
   - **统一屏蔽过滤**：通过 `BlockingRepositoryV2` 暴露轻量的非 Composable 屏蔽判定（作品 ID / 作者 ID），在单选、连选、全选与提交前统一复核，确保**离屏未组合的已屏蔽作品也不会被全选误收**；
   - **数据快照注册**：
     - `registerItemsProvider(token: Any, provider: () -> List<Illust>)` & `unregisterItemsProvider(token: Any)`；
     - 必须在调用者 Composable 内用 `DisposableEffect(token)` 注册，**禁止**放在非 Composable 的 `illustGrid` DSL 或每张懒加载卡片里；
     - Paging 3 列表一律通过 `pagingItems.itemSnapshotList.items` 实时取快照，**严禁**遍历 `pagingItems[index]` 触发预取；手动分页搜索页（`SearchResultsScreen`）的 provider 必须在调用时实时读取 `viewModel.manualIllustResults.value.items`（或经 `rememberUpdatedState` 取最新列表），**禁止**在 `DisposableEffect(token)` 里按值捕获首载前的空 `items`（因首载前后 `currentPage` 均为 `1`，固定 token 不会重注册）；
     - 含 `HorizontalPager` 的页面（`ArtworkScreen`、`LatestScreen`、`HistoryScreen`）仅让当前 `settledPage` 对应的活跃子页注册 provider，切页完成后自动 `exit()` 清空选中。
   - **行为**：
     - `enterAndSelect(illust)` / `enter()` / `toggle(illust)` / `selectRange(toIllust)` / `selectAll()` / `clearSelection()` / `exit()`；
     - **`snapshotForSubmit(): List<Illust>`**：确认下载前冻结一份按选择/展示顺序去重且剔除当前屏蔽项的不可变列表，再调用 `exit()`，防止异步入队读到已清空的集合；
     - `summary: IllustBatchDownloadSummary`（`derivedStateOf` 计算 `selectedWorkCount`、`totalOutputCount`、`ugoiraCount`；动图按 `1` 个 GIF 计数）。
2. **`LocalIllustBatchSelectionController`（严格局部注入）**：
   - `compositionLocalOf<IllustBatchSelectionController?> { null }`（或 `staticCompositionLocalOf`）；
   - **`IllustBatchSelectionHost` 不在整页顶层默认注入 `Local`**，而是提供 `ProvideIllustBatchSelection(controller) { ... }`，**只包裹实际允许批量下载的插画网格/单卡分支**；`FollowingPage`、`PagedUserList`、小说分支以及 `PictureScreen` 不包裹（或显式传 `null`），彻底杜绝用户 3 图缩略图误入多选。
3. **`IllustBatchSelectionHost`**（Composable）：
   - 接收 `scopeKey: Any`（页面活跃维度变化时自动 `exit()`）与挂起提交回调 `onEnqueueBatch: suspend (takeSnapshot: () -> List<Illust>, skipUgoira: Boolean) -> Boolean`（因 `common:ui` 不直接依赖 `DownloadManager`，由调用方接入 `DownloadManager.enqueueIllusts`：先执行前台 `prepareDownload()`，**授权通过后再调用 `takeSnapshot()` 冻结列表并返 `true` 通知宿主 `exit()`，拒权直接返 `false` 保留当前选择**）；
   - **返回与快捷键**：
     - 仅在 `controller.isActive` 且当前窗格拥有输入焦点（结合 `PaneInputState` 与 `navigationManager.topEntryId`）时注册 `NavigationBackHandler` 退出多选；**不单独重复监听 `Esc`**（`Navigation3MainGraph` 已把桌面 `Esc` 交给返回分发器）；
     - 桌面端在 `controller.isActive` 时监听 `Ctrl/Cmd + A` 的 `KeyDown` 触发 `selectAll()`（仅当当前无输入框/弹窗获得焦点时消费）；
   - 统一渲染**底部悬浮批量下载工具条**与**超阈值下载确认弹窗**；
   - 将 `selectionActive: Boolean` 与实测的底部工具条占位高度回传给宿主页面，使宿主替换原有底部 FAB 组 / 搜索页冲突底栏并同步更新列表底部留白。

### 4.2 `SquareIllustItem` / `RectangleIllustItem` 统一改造

只在 `common/ui/src/commonMain/kotlin/com/mrl/pixiv/common/compose/ui/illust/IllustItem.kt` 一处接入：

- 在 `IllustItem` 读取 `val selectionController = LocalIllustBatchSelectionController.current`；
- **非多选态**（`selectionController != null && !selectionController.isActive`）：
  - 若 `!isBlocked`，保留 `throttleClick` 导航防连点，并补上长按 `onLongClick`（触发触觉反馈 `HapticFeedbackType.LongPress` + `enterAndSelect(illust)`）；
  - 桌面端在卡片指针事件中记录主键按下时的 `Ctrl/Meta` 修饰键，实现 `Ctrl/Cmd + 点击` 直接进入多选并选中当前项；
  - 右下角 `IllustBookmarkButton` 的单击/长按手势不变（子组件优先消费，互不冲突）。
- **多选激活态**（`selectionController?.isActive == true`）：
  - **去掉 1000ms `throttleClick` 节流**：单击卡片立即响应 `toggle(illust)`（桌面端按住 `Shift` 单击触发 `selectRange(illust)`），不再触发 `onOpen` 跳转详情页；
  - 隐藏/禁用右下角 `IllustBookmarkButton`；
  - **视觉与语义**：
    - 在封面预留稳定的 `TopEnd` 角标槽位（避开页数/AI 徽标，避免动态卸载直接子节点）；
    - 未选中可选项：半透明空心勾选环（`24.dp`，带清晰描边）；
    - 已选中项：外缘 `2.5.dp` `primary` 描边 + 柔和 `primary` 叠层 + 右上角 `primary` 实心圆配 `onPrimary` `Icons.Rounded.Check`（`animateFloatAsState` 配合 `motionScheme.fastSpatialSpec()`）；
    - 已屏蔽项保持模糊且不可选；为卡片补全选中态/长按无障碍语义；
  - **重组隔离**：每张卡片用 `remember(selectionController, illust.id) { derivedStateOf { selectionController.isSelected(illust.id) } }` 只订阅自己的选中态。

### 4.3 底部悬浮批量下载工具条、确认弹窗与底部控件协同

#### 1) 底部悬浮批量下载工具条

采用 Material 3 Expressive `HorizontalFloatingToolbar` 默认配色体系（对齐 `ArtworkActionToolbar`），通过 `AnimatedVisibility` 配合 `motionScheme`（位移用 `spatial`、透明度用 `effects`）在底部居中浮现：

- 左侧关闭按钮（`Icons.Rounded.Close`）：退出多选；
- 计数摘要（**不用中点 `·` 拼接**，使用等宽数字 `tabularNumbers`）：并排展示「已选 %1$d」主文案与独立只读 `MetaPill`「%1$d 张」（窄屏自动紧凑排版）；
- 全选 / 取消全选按钮（`Icons.Rounded.SelectAll` / `Icons.Rounded.Deselect` + Tooltip）；
- 右侧主操作按钮：「下载」（未选任何项时禁用）。

#### 2) 与各页面底部 FAB / `bottomBar` / 导航栏的协同

- **全量替换冲突底部控件**：
  - `ArtworkScreen`、`HomeScreen`、`RankingScreen`、`LatestScreen`、`CollectionScreen`、`HistoryScreen`：多选激活时隐藏整个底部 FAB 组（包括「内容类型切换 FAB」与「回到顶部 FAB」），退出多选后恢复；
  - `SearchResultsScreen`：多选激活时复用 `bottomBar` 槽位替换原有翻页条/热门提示/回顶控件，退出后恢复；
  - `HistoryScreen` 保留原有 IME 避让逻辑，避免重复叠算；
- **统一底部基线与尾距**：按 `common/ui/.../layout/MainNavigationInsets.kt` 的 `effectiveBottomBaseline()` 在基线上方 `16.dp` 放置工具条（液态玻璃底栏、固定底栏、侧栏/独立页均自动适配），实测悬浮条占位高度 `H` 并通过 `baseline.fabContentBottomPadding(0, H)` 传给列表 `contentPadding.bottom` 及分页追加错误态。

#### 3) 顶栏入口与超阈值确认弹窗（已收口）

- **顶栏入口**：仅在 `ArtworkScreen` 的 `CollectionTopAppBar`（`Illust` / `Manga` Tab 可见）右侧新增「多选」图标按钮（复用 `Icons.Rounded.SelectAll` 或在 `:common:icons` 补齐 `Checklist` 图标），其他页面均由长按 / 桌面 `Ctrl/Cmd + 点击` 进入。
- **超阈值确认弹窗**：预计总输出文件数 `> 50` 时弹出确认弹窗（超过 `500` 时额外提示耗时较长，建议分批下载）；当选中作品包含动图（`ugoiraCount > 0`）时，弹窗内提供「跳过动图 (%1$d)」`Checkbox`（默认不勾选），勾选后实时重算预计下载总数，若跳过后剩余 0 项则禁用「开始下载」按钮。小批量（`≤ 50`）不弹窗直接入队。

### 4.4 各接入页面清点与隔离

| 页面 | 入口与底栏协同 | `scopeKey`（变化自动退出多选） | `Local` 注入边界与快照注册点 |
|---|---|---|---|
| `ArtworkScreen` | 顶栏多选按钮 + 替换单 FAB | `userId` + `ArtworkPage`（切 `Novel` 自动退出并隐藏顶栏按钮） | 仅包裹 `UserIllustPage`（`Illust` / `Manga`） |
| `HomeScreen` | 长按 / 键鼠 + 替换双 FAB | `appViewMode` + `HomeImageFeedMode` | 仅包裹 `RecommendGrid` 插画分支 |
| `RankingScreen` | 长按 / 键鼠 + 替换双 FAB | 实际 `mode` + `date` + `appViewMode` | 仅包裹插画排行网格 |
| `LatestScreen` | 长按 / 键鼠 + 替换双 FAB | `settledPage` + `appViewMode` + 子页筛选条件（`TrendingPage` 的 `restrict` / `CollectionPage` 的查询条件） | **仅包裹 `TrendingPage`（关注新作）与 `CollectionPage`（收藏）的插画网格；`FollowingPage` 显式 `null`** |
| `SearchResultsScreen` | 长按 / 键鼠 + 替换 `bottomBar` 冲突控件 | 结果 Tab + `searchMode` + ID/关键词 + 筛选条件 + 手动翻页 `currentPage` | **仅包裹插画网格与 ID 插画单卡分支；`PagedUserList` 显式 `null`**；手动页 provider 实时读 `viewModel.manualIllustResults.value.items`（拆出独立子 Composable，不继续膨胀 `SearchResultsScreen`） |
| `CollectionScreen` | 长按 / 键鼠 + 替换双 FAB | `uid` + 当前活跃页（插画/小说）+ `illustQuery` | 仅包裹收藏插画网格 |
| `HistoryScreen` | 长按 / 键鼠 + 替换双 FAB（保留 IME 避让） | `settledPage` 对应来源 + `state.mode` + `currentSearch` | 仅活跃 `settledPage` 的历史插画网格注册 provider |
| `ProfileDetailScreen` / `PictureScreen` / `FollowingScreen` / `PagedUserList` | **首期不接入** | — | 不提供（或显式 `null`） |

### 4.5 共享层批量入队服务：`DownloadManager.enqueueIllusts`

在 `common/repository/.../DownloadManager.kt` 抽取通用批量入队接口：

```kotlin
data class BatchDownloadEnqueueResult(
    val permissionDenied: Boolean = false,
    val enqueuedCount: Int = 0,
    val skippedAlreadyDownloadedCount: Int = 0,
    val failedCount: Int = 0,
)
```

执行流程（遵循 `AGENTS.md` 与 `docs/engineering-guardrails.md`）：

1. **前台单次权限预检与状态交接**：宿主回调先执行一次 `downloadStrategy.prepareDownload()`（含 Android 旧版存储权限与 iOS 相册授权）；若被拒，**零写库、不清空当前多选状态**，回调返回 `false`（策略侧仅提示一次）。
2. **冻结快照 + 后台入队**：权限通过后立即调用 `takeSnapshot()`（即 `controller.snapshotForSubmit()`）冻结不可变 `List<Illust>`，宿主收到 `true` 退出多选（防连点重复提交），后台在 `ProcessLifecycleScope` + `Dispatchers.IO` 串行执行：
   - `subFolder = if (requireUserPreferenceValue.downloadSubFolderByUser) illust.user.id.toString() else null`；
   - 普通插画 / 多页漫画：复用与 `PictureViewModel` 一致的按原 `index` 安全提取原图 URL 辅助函数，跳过 `originalImageURL` 为空的异常项并计入 `failedCount`，有效页在短临界区内调用内部免权限 `enqueueSinglePageLocked(...)`；
   - 动图（`Type.Ugoira`）：若未勾选「跳过动图」，在**锁外**串行调用 `PixivRepository.getUgoiraMetadata(illust.id)`（小间隔节流），拿 `zipUrls.medium` 后按 `index = 0` 入队（且查重按最终 `.gif`）；单条接口失败计 `failedCount++` 并继续，不中断整批；
   - 显式捕获 `CancellationException` 重抛，每条循环前调用 `currentCoroutineContext().ensureActive()`。
   - 下载执行并发仍完全由各平台执行入口的动态 `maxConcurrentDownloads`（`1..6`，默认 `2`）与动图转码串行许可（`1`）兜底限流。
3. **一次性汇总反馈**：
   - 队列较多时点击确认后弹轻量提示「正在加入下载队列…」；
   - 全部入队完成后通过全局一次性 Toast 汇总结果（「已添加 %1$d 项到下载队列」，若有跳过或失败则补充「已跳过 %1$d 项 / %2$d 项失败」），不写入持久 `StateFlow`，避免页面重建重放。

### 4.6 多语言资源同步

涉及下载管理分组摘要（「共 %1$d 页」「已完成 %1$d/%2$d」「%1$d 页失败」「重试全部失败」「删除整组」「第 %1$d 页」「仅看失败页 (%1$d)」等）与多选悬浮条/确认弹窗文案（含「跳过动图 (%1$d)」），全部同步覆盖 13 种语言并执行 `python3 scripts/check_localizations.py`。

---

## 5. 阶段与发版

| 阶段 | 内容 | 依赖 | 说明 |
|---|---|---|---|
| **阶段 1（前置）** | 下载管理按作品聚合：`DownloadDao` 补充按 `illustId` 查询/删除与 iOS 限量查询、`DownloadManager` 锁整理与作品级删除/重试、iOS 进度节流与前置权限、`DownloadWorker` 改用条件写、`DownloadViewModel` 单路分组与重叠 Tab 筛选、`DownloadScreen` 汇总卡 + 虚拟化展开子项 | 无 | 独立闭环、可先行提交验证，零数据库迁移风险 |
| **阶段 2（核心）** | 共享层 `DownloadManager.enqueueIllusts`（含动图 GIF 查重与空原图保护）+ `IllustBatchSelectionHost` / `IllustBatchSelectionController` + `IllustItem` 多选态（去 1s 节流）+ 底部悬浮批量下载条与确认弹窗 | 1 | 复用核心能力一次到位 |
| **阶段 3（全量接入）** | 接入 `ArtworkScreen`（含顶栏入口，满足 #197）及 `Home` / `Ranking` / `Latest` / `SearchResults` / `Collection` / `History`（做好 `FollowingPage` / `PagedUserList` 局部隔离与底栏/FAB 替换），补齐桌面快捷键与 13 语同步 | 2 | 注意控制 `SearchResultsScreen` 等大页面拆分子组件 |
| **阶段 4（验证）** | 关键单元测试、UI 离线预览审核与三端回归 | 3 | 遵循 `docs/ui-review-workflow.md` |

---

## 6. 已确认的设计结论（原待定问题收口）

1. **下载管理多页汇总卡点击分配**：**整行与展开箭头均用于展开/收起子页；点击左侧封面跳转作品详情页**（也可在更多菜单提供「查看作品」）。
2. **`ProfileDetailScreen` 2 行预览块**：**首期不接入多选**（收藏预览含其他作者作品，且页面已有「全部」入口直达 `ArtworkScreen`）。
3. **非 `ArtworkScreen` 顶栏多选入口**：**仅在 `ArtworkScreen` 的 `CollectionTopAppBar` 放置显式多选按钮**，收藏页等保留顶栏筛选空间，统一用长按 + 桌面 `Ctrl/Cmd + 点击` 进入。
4. **全选与 Paging 边界**：首期明确为**「全选当前已加载且未屏蔽作品」**，不自动追选后续翻页加载项；「拉取作者全部作品」留待后续独立需求。
5. **批量下载中的动图（Ugoira）**：**默认包含并按 1 个 GIF 计数**；仅在触发超阈值确认弹窗（`> 50` 项）且选中含动图时展示「跳过动图」复选框并实时联动计数，小批量保持无打断。

---

## 7. 回归与验证

- **构建、多语言与门禁（按 `AGENTS.md` 分开执行）**：
  - JVM 测试（带 `-PcomposePreview=true`）：
    `./gradlew :common:repository:jvmTest :common:ui:jvmTest :feature:setting:jvmTest :feature:artwork:jvmTest :feature:main:jvmTest :feature:collection:jvmTest :feature:history:jvmTest -PcomposePreview=true`
  - Android 正常调试构建：`./gradlew :app:assembleDebug`
  - FOSS 依赖门禁：`./gradlew :app:verifyFossDependencies -PapplyFirebasePlugins=false`
  - iOS Kotlin 编译：`./gradlew :common:repository:compileKotlinIosSimulatorArm64 :feature:setting:compileKotlinIosSimulatorArm64`
  - 多语言结构校验：`python3 scripts/check_localizations.py`
- **关键单元测试与 UI 测试（聚焦核心回归，不堆防御用例）**：
  - **下载聚合（阶段 1）**：
    - `groupAndFilterDownloads`：单页/多页/稀疏单条（`index > 0`）分组、排序与同时间稳定次键、聚合进度计算、`PENDING` + `RUNNING` 归入「下载中」、同时含 `FAILED` 与 `RUNNING` 在「失败」与「下载中」两 Tab 均可见、「已完成」严格全成功；
    - `DownloadManager`：作品级删除取消进行中页并删除整组（不死锁、iOS 不误拉待删页、JVM/iOS 删行后 `getDownloadState` 发射 `FAILED` 终止分享/复制监听）；作品级重试仅重入 `FAILED` 页不影响 `SUCCESS` 页；
    - `DownloadViewModelTest` & `DownloadAdaptiveLayoutTest`：保留首载 `null`、切 Tab 过滤与多页折叠/展开断言。
  - **批量入队与全局多选（阶段 2–3）**：
    - `DownloadManager.enqueueIllusts`：单图/多页/动图混合展开、空原图安全跳过、单次权限拒绝零写库、已有文件（含动图 `.gif`）跳过计数、单条动图元数据失败不中断整批、取消重抛；
    - `IllustBatchSelectionController` & `IllustItem`：无 `Local` 时行为不变；有 `Local` 时长按进入、多选单击无 1s 节流、全选走 `itemSnapshotList.items` 且过滤离屏屏蔽项、切 Tab 自动退出、返回键优先退出多选、提交冻结快照、`FollowingPage` / `PagedUserList` / `PictureScreen` 不受多选影响。
- **UI 离线预览审核**：
  - 按 `docs/ui-review-workflow.md` 审核常规手机、`320dp` 窄屏、`1.5x` 大字体、深浅色与 `840dp` 宽屏下的：下载管理多页汇总卡（折叠态与展开态，核对无中点拼接、分段圆角与窄屏按钮不挤标题）、网格多选角标与底部悬浮批量下载条（核对不遮挡三种底部导航栏与列表尾项），完成后清理临时预览与产物。
- **三端实测**：
  - Android / iOS / Desktop（macOS / Windows）：批量勾选含多页漫画与动图的 10+ 作品入队 → 核对动态并行数（`1..6`）生效 → 下载管理页查看单行聚合进度 → 展开查看单页状态与单独重试/删除 → 整组删除确认。
