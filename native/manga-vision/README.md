# 漫画识别模型

漫画文字模式在设备上定位和识别日文，再把编号、文字、目标语言和可用的标题、标签发送给用户选择的在线翻译接口。只有明确选择在线识图后才发送图片。应用安装包不含模型权重。

## 安装

在「设置 → AI 翻译设置 → 漫画识别模型」中安装检测器和 OCR。两项通过校验后即可使用。iOS 未安装专用模型时使用系统 Vision。

| 平台 | 检测包 | 识别包 |
|---|---|---|
| Android arm64、桌面 | `manga-detector-ort-v1.zip` | `manga-ocr-ort-v1.zip` |
| iOS 18 及以上 | `manga-detector-coreml-v1.zip` | `manga-ocr-coreml-v1.zip` |

- [PiPixiv-Models](https://github.com/darriousliu/PiPixiv-Models) 独立发布模型。应用仅使用[内置清单](manifest.json)指定的版本，空标签关闭下载。导入时直接选择与清单配套的 ZIP，无需解压。
- 导入或下载发布版 OCR 时，应用会从清单锁定的 Manga OCR 提交获取词表，已校验的词表可复用。首批完整离线包自带词表，导入无需联网。
- 应用核对大小和 SHA-256，临时文件验证成功后原子替换。重启时重新校验。模型和编译缓存不进入应用备份。删除模型不删除已翻译页面。
- 文件名相同不代表内容相同。重新导出可能改变摘要，使用对应的模型制品和清单。

## 运行库架构

Android Default、Android FOSS 和桌面端在 `common/repository` 中共用同一套纯 Kotlin 推理实现（基于 `ai.onnxruntime.*` Java API），并共用 [PiPixiv-Models](https://github.com/darriousliu/PiPixiv-Models) 发布的同一套 `.ort` 模型包。主仓库不再包含任何 C++ / JNI 源码或原生构建脚本，构建 Android 和桌面端均无需 NDK、CMake、Ninja 或 Python。

不同变体与平台的 Maven 依赖分工如下：

- **Android FOSS（含 F-Droid，`-PapplyFirebasePlugins=false`）**：直接使用 Maven Central 的官方 `com.microsoft.onnxruntime:onnxruntime-android`（`AndroidManifest.xml` 已移除 `TelemetryInitializer` 且运行时显式关闭遥测），可与 GitHub Release 保持 F-Droid 逐字节可复现构建。
- **Android Default（`-PapplyFirebasePlugins=true`）**：通过 Maven 引入 [PiPixiv-ONNXRuntime](https://github.com/darriousliu/PiPixiv-ONNXRuntime) 发布的精简版 `io.github.darriousliu:pipixiv-onnxruntime-android`（仅包含按 [visual.config](visual.config) 裁剪后的 arm64-v8a 运行库与官方 Java API）。
- **桌面端（macOS arm64 / Windows x86_64 / Linux x86_64）**：编译期引入纯 Java API 包 `io.github.darriousliu:pipixiv-onnxruntime-jvm`；桌面打包任务 `:desktopApp:copyOrtNativeLibrariesToDesktopResources` 从对应操作系统的 `io.github.darriousliu:pipixiv-onnxruntime-nativelib-{macos-arm64,windows-x86_64,linux-x86_64}` 提取两个原生库及第三方许可声明到 `composeResources/files/manga-vision/{libs,notices}`，运行时通过 `onnxruntime.native.path` 直接加载，避免向临时目录解包；`jvmTest` 通过 `runtimeOnly` 引入宿主机原生库包从类路径加载。

仓库解析与本地联调说明：

- `settings.gradle.kts` 在 `mavenCentral()` 之前配置了仅限定 `io.github.darriousliu` 分组的 `mavenLocal()`，便于在 Maven Central 正式发布前本地联调 [PiPixiv-ONNXRuntime](https://github.com/darriousliu/PiPixiv-ONNXRuntime)，发布后自动从 Maven Central 拉取，不影响其他依赖解析。
- 可通过以下命令验证桌面原生资源解包与防线检查：

```sh
./gradlew :desktopApp:prepareAppResources :desktopApp:verifyDesktopNativeBundle
```

更新运行库版本时，先在 [PiPixiv-ONNXRuntime](https://github.com/darriousliu/PiPixiv-ONNXRuntime) 完成各平台构建、校验与发布，再更新 `gradle/libs.versions.toml` 中的 `pipixiv-onnxruntime`（以及按需同步 Android FOSS 使用的 `onnxruntime`）。调整算子时同步核对主仓库、模型仓库和运行库仓库的 [visual.config](visual.config)。保留 `LocalModelManager.kt` 中模型要求的最低运行时版本，各平台的当前可用版本由 Gradle 从 `gradle/libs.versions.toml` 写入应用。

Android 两个变体均只打包 arm64-v8a；Default 复用精简 AAR 内的 16 KiB 页对齐动态库，FOSS 复用官方 AAR 内的 arm64-v8a 动态库。桌面安装包只携带当前平台的运行库（`libonnxruntime` 与 `libonnxruntime4j_jni`）和第三方声明。iOS 通过 Core ML 编译本地模型，检测及编码优先交由系统调度，解码优先在 CPU 上执行。每个文本框新建解码状态。内存告警或连续闲置两分钟时回收会话。

## 更新模型版本

模型转换、上游更新检查和许可审核见 [PiPixiv-Models](https://github.com/darriousliu/PiPixiv-Models)。应用 CI 不下载权重、不转换模型，也不发布模型附件。

1. 审核模型 Release 的来源、识别效果和运行时兼容性。草稿仅供测试，将配套清单的 tag 置空后可导入草稿附件。
2. [清单更新工作流](../../.github/workflows/update-manga-manifest.yml) 每周检查公开稳定版本，基于 develop 创建候选分支并尝试发起草稿 PR。仓库禁止机器人提 PR 时，可通过运行摘要中的对比链接审核。也可在正式发布后运行 `python3 scripts/update_manga_models.py v1.0.0`，将示例标签换成目标版本。脚本核对公开附件、词表和算子配置，不修改模型文件。检查清单差异后提交。
3. [兼容清单](compatible.json) 第一项保留自带词表的完整本地包。确认旧版本仍兼容时，可追加旧版完整发布清单。应用仅在重启复核已安装文件时接受这些旧摘要，且要求词表与当前版本一致。新下载始终按当前清单校验。
4. 运行 `./gradlew :common:repository:jvmTest -PcomposePreview=true --tests '*LocalModelManagerTest'`，并在目标平台验证导入、下载和识别。若需回退，恢复已验证的清单并重新构建应用。
