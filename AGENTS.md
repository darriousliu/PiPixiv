# 项目协作约定

## 项目结构与模块边界

- **应用入口**：`:app`（Android 壳）、`:composeApp`（跨平台共享主体，汇总所有 `:common/*` 与 `:feature/*`）、`:desktopApp`（JVM 桌面端）、`:iosExport` 与 `iosApp/`（iOS 端）、`:baselineprofile`。
- **共享与业务层**：`:common/*`（基础能力、数据、本地/远端数据源、网络、仓库、通用 UI 与图标等）、`:feature/*`（各业务功能模块）、`:lib_strings`（Compose Multiplatform 多语言资源）。
- **构建与独立子项目**：`build-logic/`（Gradle 约定插件与 FOSS 门禁）、`native/manga-vision/`（漫画视觉原生能力）、`web/`（独立 Web 子项目，遵循 [web/AGENTS.md](web/AGENTS.md)）。
- **依赖管理**：第三方库与插件版本统一维护在 `gradle/libs.versions.toml`；DI 使用 Koin Annotations（含根插件 `pixiv.koin-release-sorting`）。
- **Default / FOSS 变体隔离**：由 `-PapplyFirebasePlugins=true|false` 切换（默认 `true`），对应 `:common:analytics-default` 与 `:common:analytics-foss`。FOSS 运行时严禁引入 `io.kotzilla`、`com.google.firebase`、`io.sentry`、`com.google.android.gms`、`com.google.mlkit`、`com.google.android.play` 及 `:common:analytics-default`。

## 构建与验证命令

- 工具链：KMP / Desktop 使用 `jvmToolchain(25)`，Android 字节码目标为 `JVM_17`。
- 常用命令：
  ```sh
  # Android 调试构建（热重载调试请单独运行，不要与 iOS 编译任务混在同一命令中）
  ./gradlew :app:assembleDebug

  # FOSS 依赖门禁检查
  ./gradlew :app:verifyFossDependencies -PapplyFirebasePlugins=false

  # JVM 单元测试（不启动真实应用的 JVM 状态/UI 测试须带 -PcomposePreview=true，避免 HotSwan 干扰）
  ./gradlew :composeApp:jvmTest :feature:<module>:jvmTest -PcomposePreview=true

  # build-logic 插件单元测试
  ./gradlew -p build-logic test

  # 多语言结构与占位符校验
  python3 scripts/check_localizations.py
  ```
- 带 `-PcomposePreview=true` 的测试/预览与不带该参数的正常调试编译须分开验证，不混在同一次 Gradle 调用中。

## 代码风格与提交

- Kotlin 使用 Kotlin 官方代码风格，优先按 Android Studio 的项目 Code Style 格式化本次修改的文件，避免顺带格式化无关文件（下方 `Modifier` 链式调用除外）。
- Composable 函数声明 `modifier: Modifier = Modifier` 时，必须将其作为第一个可选参数（带默认值的参数），放在必填业务参数之后、其他可选参数之前；内容 lambda 可保留在末尾以支持尾随 lambda。调整参数顺序时，同步检查调用点，避免位置参数错位。
- 调用 Composable 函数传入 `Modifier` 参数时，必须显式写出 `modifier =` 命名参数前缀（如 `Box(modifier = Modifier.fillMaxSize())`、`Spacer(modifier = Modifier.height(8.dp))`），即使该参数位于首位也不要省略参数名改用位置参数传入。
- 编写 `Modifier` 链式调用时须直接按 Compose 规范格式化，不依赖 IDE 自动格式化（Android Studio 默认不在 CMP 模块触发 Modifier 格式化）：单个修饰符可同行书写（如 `modifier = Modifier.fillMaxSize()`），链式调用达到 2 个及以上修饰符时，从第一个 `.` 起每个修饰符单独换行并缩进对齐（例如 `modifier = Modifier` 后换行接 `.fillMaxWidth()`、`.padding(16.dp)`）。
- 编写或修改代码时，新增或改写的代码注释和文档注释（如 KDoc）必须使用中文。
- 保留工作区中已有的用户修改；严禁读取打印、修改或误提交 `pipixiv.jks`、`pipixiv.base64.txt`、`local.properties` 等签名与本地敏感配置；提交前检查暂存差异并运行 `git diff --check`。
- 提交信息使用中文，遵循 Conventional Commits，修复 Issue 时带上对应编号，例如 `feat(ui): 统一漫画与发现页面样式`。

## 代码审查

- 只报告本次变更引入且有证据支持的缺陷，说明触发条件和实际影响。未发现问题时直接说明，不为纯假设场景要求额外防御。
- 综合发生概率、影响程度和修复成本判断优先级。P2 默认不阻塞合并，如需阻塞须说明理由。
- 复审优先核对上轮修复和新增回归，同一根因合并报告。沿用已确认的验收标准和设计取舍，无新证据不重提已解决或已接受的问题。

## 状态与一次性事件规范

- **一次性副作用走无重放事件流**：Toast、Snackbar、自动展开面板等一次性 UI 副作用应通过 `SharedFlow(replay = 0)`（如 `BaseMviViewModel.sideEffect` 或协调器事件流）发送并由页面消费；禁止在页面用 `LaunchedEffect` 观察持久化在 `StateFlow` / 单例中的状态（如 `Failed`、`Translated(fromCache = false)`）直接弹提示，避免从设置页返回、切全屏或翻页重建组合时重放。
- **单例驱动的待确认状态必须从源头清理**：由 `@Single` 协调器或仓库持有的待确认弹窗状态，在用户确认或取消时必须同步清除或回退到此前状态；禁止仅在页面用局部 `remember` 标记隐藏，否则页面重建、跨页切换（如详情页 ↔ 全屏页）或切页后再切回时会重复弹窗。
- **依赖外部配置的失败/拦截态须随配置恢复失效**：与设置项、模型或本地能力相关的失败态或错误横幅（如 `aiTranslationConfig`、本地 OCR 就绪态、图片修订），须记录对应配置指纹/修订并在配置变化或页面预加载时清理已失效状态，避免用户去设置修复后返回仍停留在旧错误态或重复跳设置。
- **多页预组合容器内的弹窗与事件须校验激活态**：在 `HorizontalPager` 等会预组合相邻页的场景（如 `PictureScreen`）中，响应事件流或弹出对话框前须校验 `isActivePage()` 与当前页匹配，防止非激活缓存页误触发提示或弹窗。

## 后台任务、并发与文件落盘规范

- **执行入口显式限流并隔离重资源阶段**：WorkManager 不限制 `CoroutineWorker` 并发度，批量下载、转码/编解码等重内存或重 I/O 后台任务必须在执行体入口（标记 `RUNNING` 与发起网络/磁盘操作前）通过 `Semaphore` 限流并对重计算阶段单独串行隔离，防止冷启动恢复或积压队列触发 OOM 崩溃循环；长生命周期协程作用域须使用 `SupervisorJob()`。
- **大文件流式落盘与临时文件原子提交**：网络下载与转码输出严禁整包读入堆内存（如 `readRawBytes()`）或直接写入用户最终目录；须流式写入带任务标识的临时文件、用 `.use {}` 确定性关闭底层流，在完成且确认未取消后再原子移入目标路径，并在 `finally` 中清理临时文件。
- **高频回调必须双条件节流且禁止整行写库**：下载进度等按网络分片触发的回调须按最小时间间隔与最小步长节流（保持单调递增并放行首次有效进度与 `1.0f` 完成态），仅更新必要字段并节流日志，防止 Room 事务与 `TriggerBasedInvalidationTracker` 失效风暴。
- **规范协程取消并按代际（attempt token）防旧任务污染**：显式捕获 `CancellationException`（挂起清理放入 `withContext(NonCancellable)` 后必须重抛），并在 `catch (e: Exception)` 入口先执行 `coroutineContext.ensureActive()` 避免取消引发的 `IOException` 被误标失败；同键重入队须按单调递增代际（如 `createTime`）取消并 `join` 旧任务后再申请并发许可，禁止 `putIfAbsent` 静默丢弃；启动、进度、失败、成功与取消写库均须携带代际条件并校验影响行数；同步编解码/拷贝循环须插入 `ensureActive()` 检查点。

## 桌面端发布与 build-logic 规范

- **保持桌面端 ProGuard 字节码校验顺序**：桌面端 `configureDesktopProguardBytecodeVerification` 必须挂载在 `configureDesktopSentryMapping` 及任何 JAR 签名之前，确保先完成全量 `-Xverify:all` 校验与栈图帧修复，再注入映射元数据或签名。
- **构建子进程必须使用项目 Toolchain，严禁混用 Daemon JDK**：`build-logic` 中 fork `java` 子进程或解析 Multi-Release JAR / 字节码时，必须通过 `JavaToolchainService` 获取目标 `JavaLauncher` 并将目标主版本贯通到索引、ASM 层级解析、任务 `inputs` 与版本断言，禁止依赖 Gradle Daemon 的 `java.home` / `Runtime.version()`；独立子进程入口须保持 Java/Kotlin 17 基线目标，任务 `doLast` 须使用独立可序列化 `Action<Task>` 以兼容 Configuration Cache。
- **构建门禁严禁静默吞掉版本或格式错误**：字节码校验等门禁对 `VerifyError`、`ClassFormatError` 及 `UnsupportedClassVersionError` 一律阻断构建且不改写产物，仅按规范跳过合法项（如高于目标版本的 Multi-Release 条目）。
- **防范跨平台文件锁与文本夹具换行符差异**：原位替换 JAR/文件前须确保所有句柄已关闭或独立子进程已退出（避免 Windows 文件锁）再原子移动；按精确字节/哈希断言的文本测试夹具须在 `.gitattributes` 固定 `text eol=lf` 并在测试读取时归一化换行符，防止 Windows `core.autocrlf=true` 误报失败。

## Compose UI 规范

- 设计与主题遵循 [DESIGN.md](DESIGN.md) 与 [docs/design-language/design.md](docs/design-language/design.md)（Material 3 Expressive 主题、配色角色、排版、间距与圆角），新组件先对照调试包「关于 → 组件样张」页（`feature/setting/.../gallery/ComponentGalleryScreen.kt`）。
- **克制相连按钮组并严守设置控件分工**：本质为「开/关」或「关闭 + 单一行为」的二态配置一律用 `SettingSwitchRow`（跨平台选项数不同时按平台分别选控件），禁止用 2 格 `SettingChoiceGroupRow` 冒充开关；带说明的单选项优先使用 `SettingChoiceRow(supportingText = ...)`，避免同分组/同页连续堆叠按钮组，也禁止在 320dp `1.3x` 或 13 语下会等宽截断、长短失衡（如数字与长词 4 等分）或属于列表筛选的场景滥用按钮组（详见 [docs/engineering-guardrails.md](docs/engineering-guardrails.md) §4）。
- **控制单体 Composable 规模并按职责拆分**：全项目各端的 Composable 页面与组件在状态、分支或布局膨胀时须及时拆分为状态控制器、弹窗/Sheet 宿主、操作栏与子布局，保持重组边界清晰和代码可维护性，并避免巨型函数堆积过多局部槽位触发 ProGuard/R8 或字节码校验边界缺陷（如非法 `StackMapTable`）。
- 分页页面复用 `ContentPullToRefreshBox`、`PagingContentState` 和 `PagingAppendState`：
  - 首载或零数据重试使用页面状态，有内容时刷新使用下拉指示器，追加分页使用底部状态；
  - 传入真实 `isRefreshing`，仅控制指示器可见性，避免破坏加载中禁止重复刷新的行为；
  - 分页状态项只在需要时加入列表，错误提示应保留已有内容并避开底部按钮。
- 普通空态、异常态复用 `ContentEmptyState` / `ContentErrorState`；空态的操作按钮通过 `action` 插槽放在文案下方。
- 新增或调整页面、列表条目、按钮、筛选面板等 UI 时，须通过临时 Compose Preview 离线截图审核后再清理；详见 [docs/ui-review-workflow.md](docs/ui-review-workflow.md)。

## 测试范围

- 实施前按涉及的状态、兼容性和回归风险评估复杂度。非复杂需求或修复复用受影响的现有测试，新增验证仅使用临时测试或预览，验证后删除，不纳入提交；复杂变更可为现有测试未覆盖的关键回归补充长期测试。
- 新增或调整测试时，不添加过多防御性测试，只保留与本次改动直接相关的关键边界和实际回归测试，例如配置兼容、重要状态切换与恢复、导航层级等。
- 优先复用现有测试，同一风险保留最小必要覆盖；避免重复断言、无业务差异的逐项穷举、逐个按钮的简单回调验证，以及仅验证框架或序列化库默认行为的测试，不为追求覆盖率扩充用例。
- 简单样式和低风险布局调整通过 [docs/ui-review-workflow.md](docs/ui-review-workflow.md) 流程验证；交互或业务行为变化须运行受影响的现有测试，并验证本次改动涉及的关键边界。
- 涉及并发状态机（取消、重试、重入队、文件落盘）或构建期门禁的改动，不能只单测纯辅助工具类或仅测正常路径：须通过最小化 `internal` 注入直接验证策略类的竞态与取消路径，构建门禁须覆盖失败阻断路径与 Gradle TestKit `--configuration-cache` 复用，并确保 `build-logic` 变更通过 Linux 与 Windows CI 的 `:build-logic:test`。

## 多语言资源同步

- 多语言变更必须覆盖项目支持的全部 13 种语言并在同一次改动中完成，不得依赖默认语言回退、空文本或复制其他语言文案来掩盖漏译：简体中文（默认 `values`）、繁体中文（`values-zh-rTW`）、英语、日语、韩语、德语、法语、西班牙语、葡萄牙语、俄语、阿拉伯语、印地语、土耳其语。
- 以 `lib_strings/src/commonMain/composeResources/values/` 为基准，检查所有 `values-*` 目录下的全部 XML（含按功能拆分的文件，不能只查 `strings.xml`）。仅基准明确标记 `translatable="false"` 的固定名称、协议等资源可免翻译，不得为跳过翻译而添加该标记。
- **新增**资源时补齐全部语言译文；**修改**原文含义、术语或参数时逐一审核并同步全部语言（若某语言现有译文仍准确可保留，但须在验证说明中注明）；**删除或重命名**资源时同步清理或重命名所有语言中的旧 key 并更新代码引用。
- 各语言保持格式占位符编号、类型和数量一致（如 `%1$s`、`%2$d`，可按语序调整位置），正确保留换行、转义、XML 实体和标记；数组条目对应，复数资源符合目标语言规则并包含 `other`。
- 简体和繁体中文里，汉字与英文、数字（含 `%1$d` 等占位符）之间加一个半角空格（如「导出 Token」「第 %1$d 页」），中文标点两侧不加，日语不加。
- 涉及 iOS 原生权限说明等文案时同步检查 `iosApp/iosApp/*.lproj/InfoPlist.strings`；新增或移除语言时同步更新 Compose 资源、iOS 本地化目录与 Xcode 语言配置，以及 `LanguageHelper.kt` 中的应用语言列表。
- 完成后执行 `python3 scripts/check_localizations.py` 并逐语言审核译文语义，运行相关资源编译检查；涉及 UI 布局调整时继续遵循 [docs/ui-review-workflow.md](docs/ui-review-workflow.md)。

## 专项流程文档（按需阅读）

- **工程稳定性与构建防错细则**：改动后台下载/并发状态机、大文件流式落盘、桌面端 ProGuard/字节码校验、Gradle `build-logic`、跨平台字节级测试夹具或设置类 UI 控件选型时，须先阅读 [docs/engineering-guardrails.md](docs/engineering-guardrails.md)。
- **版本发布（Git Flow / GitHub Release）**：执行发版或升级版本号前，必须先阅读并严格执行 [docs/release-workflow.md](docs/release-workflow.md)。
- **Compose UI 预览与视觉验证**：需要创建临时 Preview、运行离线截图与审核清理时，必须先阅读并遵循 [docs/ui-review-workflow.md](docs/ui-review-workflow.md)。
- **设计语言与配色规范**：[DESIGN.md](DESIGN.md) 与 [docs/design-language/design.md](docs/design-language/design.md)。
