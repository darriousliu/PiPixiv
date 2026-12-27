# 工程稳定性与构建防错细则

本文档沉淀自线上真实事故与 PR 评审/CI 暴露的典型问题（包括桌面端 ProGuard 字节码校验崩溃 `PIPIXIV-3Z` / PR #191、批量下载 OOM 崩溃循环 `PIPIXIV-47` / PR #192，以及设置页相连按钮组滥用与窄屏/多语截断治理），在改动后台调度、并发状态机、大文件 I/O、桌面端发布构建、`build-logic` 或设置与表单类 Compose UI 之前须对照核对，避免重复踩坑。

---

## 1. 后台任务并发控制与防 OOM 崩溃循环

### 1.1 并发上限必须挂在执行入口，而非仅靠入队侧控制

- **真实教训（`PIPIXIV-47`）**：
  - Android WorkManager **不会限制 `CoroutineWorker` 并发度**。当用户批量入队近百张作品或崩溃后冷启动恢复时，应用在 3 秒内同时拉起 94–99 个 `DownloadWorker.doWork()`，在 128 MB Dalvik 堆设备上迅速耗尽堆内存触发 OOM；进程崩溃后 WorkManager 自动将中断的 `RUNNING` 任务重置为 `ENQUEUED`，下次启动再次瞬间拉起近百并发，形成**无限 OOM 崩溃循环**（一次风暴衍生 12 条 Sentry OOM Issue）。
  - 桌面端 `JvmDownloadStrategy` 原先也无并发上限，且使用未带 `SupervisorJob()` 的 `CoroutineScope(Dispatchers.IO)`，单任务异常还可能波及整个作用域。
- **硬性规范**：
  1. 批量网络下载、图片/动图编解码等重内存或重 I/O 后台任务，必须通过 `Semaphore` 显式限制并发度，并对高内存计算阶段单独隔离上限（例如下载并发 `3`、动图转码串行 `1`，参考 `DownloadConcurrencyLimiter`）。
  2. 并发许可的获取必须放在**执行体入口**（标记 `RUNNING`、上报启动埋点及发起 HTTP/文件 I/O 之前），不能只限制入队侧；这样即使旧版本设备已经在 WorkManager 数据库里积压了上百个 `ENQUEUED` 任务，升级后也能立刻被兜底限流，打破崩溃循环。
  3. 长生命周期后台协程作用域必须显式包含 `SupervisorJob()`。

### 1.2 高频进度回调必须双条件节流，禁止按网络分片全行写库

- **真实教训（`PIPIXIV-47`）**：
  - Ktor `onDownload` 回调按网络分片高频触发，原实现每次回调都执行整行 `downloadDao.update(entity)` 与 `Logger.d`。高并发下每秒产生大量 Room 写事务与 `TriggerBasedInvalidationTracker` 失效通知，驱动下载管理页持续全量重组并进一步放大堆分配。
- **硬性规范**：
  1. 进度持久化须同时按**最小时间间隔 + 最小步长**节流（如 `DownloadProgressThrottle` 的 `250ms` + `2%`），保证进度单调递增，同时始终放行首次有效进度与最终 `1.0f` 完成态。
  2. 分片回调内禁止执行整行 `DAO.update(entity)` 或无节流日志打印；优先使用仅更新必要列且带状态/代际约束的定向 SQL。

---

## 2. 协程取消、重入队状态机与大文件落盘

### 2.1 严禁吞掉 `CancellationException`，且须防范取消路径抛出 `IOException`

- **真实教训（`PIPIXIV-47` 及 PR #192 初版）**：
  - `DownloadWorker.doWork()` 原先用 `catch (e: Exception)` 吞掉了 `CancellationException`，当 WorkManager 因网络约束变化、10 分钟执行时间窗或系统回收暂停任务时，错误地将数据库状态写成 `FAILED`，破坏自动续传。
  - 在 `JvmDownloadStrategy` 中，取消正在进行的网络 I/O 时，底层流或客户端可能抛出 `IOException` 而非 `CancellationException`；PR #192 初版在 `catch (e: Exception)` 中未校验协程是否已取消，导致被新尝试替换或被用户取消的旧任务把错误误记为 `DownloadFailed` 并覆盖数据库状态。
- **硬性规范**：
  1. 所有含数据库或状态机副作用的挂起执行体都必须显式 `catch (e: CancellationException)`：若需执行挂起清理或状态回退（如 WorkManager 暂停回退为 `PENDING`），须包裹在 `withContext(NonCancellable)` 中，清理完成后**必须重新抛出 `CancellationException`**。
  2. 在 `catch (e: Exception)` 入口第一时间调用 `coroutineContext.ensureActive()`：若当前协程实际上已被取消，立即转为抛出 `CancellationException`，避免将取消中断产生的 `IOException` 误判为业务失败。

### 2.2 同键重入队必须按尝试代际替换并等待旧任务退出，禁止 `putIfAbsent` 静默丢弃

- **真实教训（PR #192 初版引入、二轮修复）**：
  - PR #192 初版在 `JvmDownloadStrategy.enqueue` 中使用 `if (jobs.putIfAbsent(key, job) == null) job.start() else job.cancel()`。
  - 当 `DownloadManager.enqueueDownload` / `retryDownload` 对同一 `(illustId, index)` 写入了带有新 `createTime` 的 `PENDING` 记录并调用 `enqueue` 时，如果旧任务尚未从 `jobs` 中移除，**新任务会被直接 `cancel()` 丢弃**；而旧任务因数据库 `createTime` 已变，其带条件写库匹配不到行，最终导致新记录永久卡死在 `PENDING`。
- **硬性规范**：
  1. 支持覆盖/重试的后台任务必须绑定单调递增的尝试代际标识（如 `createTime`）。
  2. 重入队时在同步锁内比较代际：当新尝试 `expectedCreateTime >= existing.createTime` 时，用新 `ActiveJob(expectedCreateTime, job)` 替换旧条目并取消 `previousJob`。
  3. 新任务以 `CoroutineStart.LAZY` 启动，在申请 `Semaphore` 并发许可**之前**先执行 `previousJob?.join()`，确保旧任务完全退出并释放资源后新任务再占位执行。
  4. `finally` 清理任务映射时，必须在锁内校验对象恒等（`jobs[key]?.job === currentJob`），防止旧任务退出时误删新任务的映射项。

### 2.3 全链路数据库写入必须携带代际条件

- **真实教训（PR #192 初版引入、二轮修复）**：
  - 仅在最终 `SUCCESS` 时使用 `updateActiveAttempt` 是不够的。初版在启动 `RUNNING`、分片 `onDownload` 进度、`catch` 写 `FAILED` 与 `cancel()` 时仍使用无代际校验的 `update(entity)` / `updateProgress(illustId, index, progress)`，垂死的旧任务仍能把新尝试的进度或状态覆写脏。
- **硬性规范**：
  1. 启动（`RUNNING`）、进度更新、失败（`FAILED`）、成功（`SUCCESS`）及取消路径的写库，全部通过带 `createTime = expectedCreateTime` 且限定活跃状态（`PENDING` / `RUNNING`）的条件更新完成（如 `DownloadDao.updateActiveAttempt`）。
  2. 写入启动态与成功态后须检查影响行数（`updated > 0`），行数为 `0` 说明该尝试已被删除或替换，应立即终止后续操作且不误报成功埋点。

### 2.4 大文件流式写入临时文件、同步循环检查取消、完成后原子提交

- **真实教训（`PIPIXIV-47` 及 PR #192 初版）**：
  - 原 `JvmDownloadStrategy` 使用 `response.readRawBytes()` 将整张原图或整包动图 ZIP 全量读入堆内存后再写文件。
  - PR #192 初版虽改了流式下载，但动图转码 `handleUgoira` 仍直接打开用户最终目录下的 `gifFile.outputStream()` 写入，未用 `.use {}` 包裹底层 `OutputStream`，且逐帧编码循环没有 `ensureActive()` 检查点；中途取消或异常会导致：
    1. 最终目录残留损坏的半成品 `.gif`（Windows 下未关闭句柄还会阻塞后续删除/覆盖）；
    2. 取消后编码不会提前中断，持续霸占唯一的动图转码许可，阻塞用户立即重新下载。
- **硬性规范**：
  1. 网络文件下载一律流式落盘（如 `prepareGet` + `bodyAsChannel().copyTo(FileChannel)`），严禁整包 `readRawBytes()`。
  2. 编解码/下载一律先写入带任务区分标识的临时文件（例如包含 `illustId` 与 `index` 的 `.tmp` / `.gif.tmp`），底层 `OutputStream` / `ZipFile` / 编码器全部使用 `.use {}` 确定性关闭。
  3. 同步 CPU/I/O 循环（如逐帧解码/编码）与网络回调内必须插入 `currentCoroutineContext().ensureActive()` 检查点，保证取消后尽快退出并释放并发许可。
  4. 仅在全部内容落盘且再次通过 `ensureActive()` 后，才通过 `Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)` 原子移入最终目录；`finally` 中无条件删除临时文件。

---

## 3. Composable 规模治理、桌面端字节码安全与 `build-logic` 构建规范

### 3.1 全项目控制单体 Composable 规模，并保持桌面端 ProGuard 后置校验顺序

- **真实教训（`PIPIXIV-3Z`）**：
  - 上游 ProGuard Preverifier 存在缺陷（`Guardsquare/proguard#443`，截至 7.10.0 仍未关闭）：当方法存在大量局部变量并发生 `long`/`double` 槽位复写时，即使关闭优化仍可能在分支汇聚点生成非法 `StackMapTable`，导致桌面端发布包进入特定页面时才抛出 `java.lang.VerifyError: Inconsistent stackmap frames`。
  - 原 `PictureScreen` 膨胀到约 1,100 行、90+ 局部槽位成为直接诱因；同时单体 Composable 过度膨胀本身也会在 Android / iOS / Desktop 全端恶化重组粒度、可读性与预览复用性，且第三方 Compose 库（如 `compose-material3`）也存在同类字节码校验风险，普通 Debug 构建和不带 `-Xverify:all` 的启动无法提前暴露。
- **硬性规范**：
  1. **全项目适用**：任意平台/共享模块的 Composable 页面或组件一旦出现状态、分支或布局膨胀，须及时按职责拆分为状态控制器、弹窗/Sheet 宿主、操作栏、内容区与子组件，严禁放任单个 Composable 堆积成数百上千行巨型函数。
  2. 桌面端 `proguardReleaseJars` 已接入构建期全量 `-Xverify:all` 校验与 ASM `StackMapTable` 自动修复（`configureDesktopProguardBytecodeVerification`）；该步骤**必须挂载在 `configureDesktopSentryMapping` 以及任何 JAR 签名任务之前**，确保先完成字节码修复与复验，再计算或注入 Sentry 映射 UUID。
  3. 校验器通过 `Class.forName(name, false, loader)` + `getDeclaredMethods()` 触发完整链接校验且不执行 `<clinit>`，并在独立子进程中清除 `JAVA_TOOL_OPTIONS` 等外部环境变量，防止绕过 `-Xverify:all` 或污染 stdout。

### 3.2 `build-logic` 外部子进程与版本解析严禁依赖 Gradle Daemon JDK

- **真实教训（PR #191 初版引入、二轮修复）**：
  - PR #191 初版直接用 `System.getProperty("java.home")` 与 `Runtime.version().feature()` 启动校验子进程、建立 Multi-Release JAR 索引和解析 ASM 类层级。当本地或 CI 的 Gradle Daemon 运行在 JDK 21 而项目编译目标是 JDK 25 时，子进程会用错 JDK 版本。
  - 同时 `build-logic` 未显式固定 Java/Kotlin 编译目标，若用 JDK 25 编译出独立子进程入口类 `DesktopProguardBytecodeVerifierMain`，在低版本 JDK（如测试或本地 JDK 17/21）上根本无法启动。
- **硬性规范**：
  1. `build-logic` 中任何需要 fork `java` 子进程或按目标 JVM 版本读取 Multi-Release JAR / 字节码的逻辑，必须通过项目 `JavaToolchainService`（优先跟随 `JavaPluginExtension.toolchain`，缺省按项目目标 JDK 25）解析 `JavaLauncher`，并将目标主版本贯通到：
     - 子进程启动命令及子进程回报的 `runtimeFeatureVersion == targetJavaFeatureVersion` 断言；
     - Multi-Release JAR 条目索引（`buildLoadableEntryIndex`）与 ASM 类层级解析（`JarClassHierarchyResolver`）；
     - Gradle Task 的 `inputs.property(...)`，保证切换目标 JDK 时触发重跑而非误命中缓存。
  2. `build-logic` 已在 `build-logic/build.gradle.kts` 固定 `JavaCompile.options.release = 17` 与 `kotlin.compilerOptions.jvmTarget = JVM_17`，切勿随意移除，以确保零依赖子进程入口跨 JDK 可执行。
  3. 挂载到任务的 `doLast` 须使用独立可序列化 `Action<Task>` 类并仅持有 `Provider` / 不可变数据，严禁捕获 `Project` 实例，保持 Gradle Configuration Cache 兼容。

### 3.3 构建门禁严禁静默吞掉版本或格式错误

- **真实教训（PR #191 初版引入、二轮修复）**：
  - `DesktopProguardBytecodeVerifierMain` 初版捕获了 `UnsupportedClassVersionError` 并记作 `skippedLinkageCount++`。结合前述 Daemon JDK 错配问题，高版本顶层 `.class` 或错配 JDK 不会触发构建失败，反而静默变成“校验通过”。
- **硬性规范**：
  1. 校验门禁对 `VerifyError`、`ClassFormatError` 及其子类 `UnsupportedClassVersionError` 一律作为阻断性失败上报；对不可修复错误（如 `UnsupportedClassVersionError`）不得尝试改写产物 JAR，直接中断构建。
  2. 仅允许跳过明确符合规范的可忽略项：Multi-Release JAR 中版本号严格大于目标 JVM 主版本的 `META-INF/versions/<v>/` 条目（在索引阶段过滤），以及可选平台依赖引起的 `NoClassDefFoundError` 等非字节码损坏链接异常（保留可观测计数）。

### 3.4 跨平台文件锁与字节级测试夹具换行符防护

- **真实教训（PR #191 二轮、三轮修复）**：
  - Windows 对仍在当前 JVM 中打开的 JAR 持有文件锁，原位修改前必须在独立子进程执行校验并等待子进程退出，或先显式关闭所有流/句柄，再通过临时文件 + `Files.move(..., ATOMIC_MOVE / REPLACE_EXISTING)` 原子替换。
  - 将 `:build-logic:test` 接入 Windows CI 后，`DesktopSentryMappingTest` 立刻失败：原因是 Windows Git 在 `core.autocrlf=true` 下将 `build-logic/src/test/resources/desktop-sentry/mapping.txt` 检出为 CRLF，改变了文件字节内容与计算出的 Sentry UUID。
- **硬性规范**：
  1. 任何按精确字节、长度或哈希参与断言的文本测试夹具（如 ProGuard `mapping.txt`），必须**双重防护**：
     - 在仓库根目录 `.gitattributes` 显式声明 `text eol=lf`；
     - 在测试读取夹具时归一化换行符（`.replace("\r\n", "\n")`），避免用户本地已有 CRLF 检出时误报失败。
  2. 桌面端 CI（Linux 与 Windows 的 `develop.yml` / `release.yml`）已包含 `:build-logic:test`，改动 `build-logic` 时须保持该门禁并通过跨平台运行。

---

## 4. UI 控件选型与相连按钮组（ButtonGroup）防滥用

### 4.1 开关一律用 `SettingSwitchRow`，禁止用 2 格相连按钮组冒充开/关

- **真实教训（全屏预览设置重构）**：
  - 在「浏览设置 → 全屏预览」初版实现中，移动端「点击翻页方式」仅有 `关闭 / 画面边缘` 两个选项，却为了与桌面端 3 态（`关闭 / 画面边缘 / 鼠标左右键`）共用同一段 `SettingChoiceGroupRow` 代码，将本质上是开关的功能做成了 2 格相连按钮组，且副标题直接写着「开启后点击画面左右边缘……」，交互语义与视觉权重双重错配。
- **硬性规范**：
  1. 凡本质为「开启 / 关闭」或「关闭 + 单一行为」的二态配置，**必须使用 `SettingSwitchRow`**（整行可点、`role = Switch`），严禁用 2 格相连按钮组替代。
  2. 同一数据模型在跨平台选项数量不同时（例如移动端为二态开关、桌面端为三态枚举），**按平台分别选择最恰当的控件**（如移动端用 `SettingSwitchRow`、桌面端用带说明的 `SettingChoiceRow`），禁止为了少写一个 `if (isDesktop)` 分支而让移动端退化为 2 格按钮组。

### 4.2 严禁因需要副标题而滥用按钮组，并严守等宽截断与单页强调预算

- **真实教训（`BrowsingSettingScreen` 重构与全仓库按钮组审计）**：
  - **组件层诱因**：原 `SettingChoiceRow` 缺少 `supportingText` 参数（而 `SettingChoiceGroupRow` 有 `description`），导致开发者只要想给单选项配一句副标题说明，就会被迫选用 `SettingChoiceGroupRow`。
  - **单页堆叠失衡**：`BrowsingSettingScreen` 总共仅 10–12 行可见设置，一度在同页堆叠了 6–7 个 `SettingChoiceGroupRow`，超过半屏被高饱和 `secondary` / `secondaryContainer` 按钮条占满，失去视觉主次节奏。
  - **等宽截断永久不可读**：`SettingConnectedChoices` / `SettingChoiceGroupRow` 采用 `weight(1f)` 等宽布局、`maxLines = 1, TextOverflow.Ellipsis` 且**没有展开态**；一旦截断，选项含义即永久丢失（而 `SettingChoiceRow` 展开下拉菜单可完整展示所有文案）。在 320dp 窄屏（`1.3x` 字体缩放）下，卡片内按钮组单格净文本宽度：2 格约 `111dp`、3 格仅 `68dp`（约 3.7 个汉字）、4 格仅 `46.5dp`（约 2.5 个汉字）：
    - 「作品展示列数（竖屏/横屏）」的 `2 / 3 / 4 / 自适应` 4 等分既让数字项浪费空白，又在 320dp `1.3x` 预览中直接把中文「自适应」截断成 `自...`（俄文、印地文在 412dp 也会截断）；
    - 「点击翻页方式」（西语 17 字符 / 葡语 15 / 法语 14 / 英语 13）与全仓库审计发现的「漫画阅读方向」（葡语达 34 字符、西语 30 字符）在按钮组下大面积截断；
    - 统计页「常看标签筛选」用等宽按钮组替代了 `PillFilterChip`，违背「筛选用 FilterChip」的意图分工。
- **硬性规范**：
  1. **补齐并优先使用带说明的菜单行**：需要副标题说明的单选项，优先使用 `SettingChoiceRow(..., supportingText = ...)`，不再以「需要说明文字」为由改用 `SettingChoiceGroupRow`。
  2. **克制按钮组强调预算**：同一设置分组通常最多保留 **1 个** 高频核心焦点项使用 `SettingChoiceGroupRow`（如「图片预览 → 预览图片质量」的 `中等 / 高 / 原图`），严禁在同一分组或同一设置页连续堆叠多个按钮组；仅在宽屏生效或低频默认配置（如「作品详情宽屏布局」「全屏预览画质」「鼠标滚轮行为」）一律用 `SettingChoiceRow`。
  3. **多语与窄屏截断一票否决**：只有当 2–4 个选项在全部 13 种支持语言及 320dp `1.3x` 大字下都不截断、且各选项视觉长度均衡（不出现 `2 / 3 / 4` 与长词混排的 4 等分失衡）时，才允许使用相连按钮组；否则一律改用 `SettingChoiceRow`。
  4. **严守控件意图边界**：列表内容筛选用 `PillFilterChip`（`FlowRow` 自适应宽度），只读元信息用 `MetaPill`，并列内容页用 `Tabs`，严禁用等宽相连按钮组替代列表筛选或元信息展示。

---

## 5. 并发状态机与构建基础设施的测试验证闭环

PR #191 与 PR #192 的初版缺陷有一个共同根源：**初版只验证了“最容易测的局部正常路径”，跳过了核心状态机集成、失败阻断路径与跨平台 CI 覆盖**。后续涉及同类改动时，须遵循以下验证要求（与 `AGENTS.md` 中的测试范围原则一致，只覆盖关键回归，不堆砌无意义用例）：

1. **并发/状态机改动不能只测纯工具类**：
   - 仅测 `DownloadExecutionControlTest`（信号量与节流器）无法暴露 `JvmDownloadStrategy` 里的重入队丢弃、取消抛 `IOException` 写脏状态、动图直写半成品等真实缺陷。
   - 若策略类依赖全局单例或文件系统导致不可测，应提供最小化的 `internal` 构造函数注入 `DownloadDao`、Mock HTTP 客户端、临时目录与限流器，直接覆盖并发竞态、重入队替换、取消与中途失败的端到端状态机行为。
2. **构建门禁必须测“失败阻断路径”与 Configuration Cache**：
   - 除“能修复/能通过”外，必须构造反例验证“不该放过的错误会被阻断且不篡改产物”（例如高版本顶层 `.class` 触发 `UnsupportedClassVersionError`）。
   - 修改 `build-logic` 任务装配、Toolchain 或 `doLast` 时，须用 Gradle TestKit 验证 `--configuration-cache` 首次执行与二次 `UP-TO-DATE` 复用。
3. **跨平台与受限环境补齐闭环**：
   - 本地若因离线或单操作系统无法运行完整 Gradle / Windows 测试，须明确披露未本地验证的范围，并确保对应测试任务已接入 CI、在 PR 最终提交全部跑绿后再合并。

---

## 6. 修改前 / 评审前快速检查清单

- [ ] **后台并发**：新增或修改批量下载、转码、同步任务时，并发上限是否挂在执行入口，而非仅靠入队侧？长生命周期作用域是否带 `SupervisorJob()`？
- [ ] **写库节流**：进度或状态高频回调是否已按时间 + 步长节流，避免按分片全行 `update` 与刷屏日志？
- [ ] **取消与重入队**：是否显式处理并重抛 `CancellationException`？`catch (e: Exception)` 入口是否先 `ensureActive()`？重入队是否按代际替换、取消并 `join` 旧任务，且所有写库都携带代际条件？
- [ ] **文件落盘**：大文件是否流式写入临时文件、用 `.use {}` 关闭流、在同步循环插 `ensureActive()`、最后原子移入最终目录并在 `finally` 清理临时文件？
- [ ] **Composable 规模（全端适用）**：新增或迭代复杂页面/组件时，是否已将膨胀的状态、弹窗/Sheet、操作栏与子布局按职责拆分为独立 Composable，避免巨型单函数？
- [ ] **设置控件与按钮组防滥用**：是否杜绝用 2 格相连按钮组冒充开/关（改用 `SettingSwitchRow`）？带说明的单选项是否优先用 `SettingChoiceRow(supportingText = ...)` 而非堆叠 `SettingChoiceGroupRow`？使用按钮组时是否已核验 320dp `1.3x` 与 13 语均无等宽截断，且未用按钮组替代 `PillFilterChip` 筛选？
- [ ] **桌面字节码与构建**：桌面 ProGuard 字节码校验是否位于 Sentry 映射与签名之前？
- [ ] **Toolchain 与门禁**：`build-logic` 是否通过 `JavaToolchainService` 获取目标 JDK（而非 Daemon JDK）？门禁是否拒绝静默吞掉 `UnsupportedClassVersionError` / `ClassFormatError`？`doLast` 是否兼容 Configuration Cache？
- [ ] **跨平台与测试闭环**：字节级文本测试夹具是否固定 LF 且测试侧归一化？是否直接测试了策略状态机与门禁失败路径，且 `:build-logic:test` 已在 Linux / Windows CI 通过？
