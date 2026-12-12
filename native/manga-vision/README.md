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

## 构建运行库

不同变体和平台的本地推理运行时分工如下：

- **Android FOSS（含 F-Droid，`-PapplyFirebasePlugins=false`）**：直接使用 Maven Central 的官方 `com.microsoft.onnxruntime:onnxruntime-android`（清单已移除 `TelemetryInitializer` 并关闭遥测），通过纯 Kotlin 调用官方 Java API，无需 NDK、CMake、Ninja、Python 或本地原生编译，可与 GitHub Release 保持 F-Droid 逐字节可复现构建；且与 Android Default 和桌面共用同一套 [PiPixiv-Models](https://github.com/darriousliu/PiPixiv-Models) 的 `.ort` 模型包。
- **Android Default（`-PapplyFirebasePlugins=true`）和桌面**：共用 [JNI 推理实现](vision.cpp) 桥接库与精简版 ONNX Runtime。精简版运行库由 [PiPixiv-ONNXRuntime](https://github.com/darriousliu/PiPixiv-ONNXRuntime) 单独构建，[运行库锁定清单](runtime-lock.json) 指定上游版本与提交、SDK 标签、[算子配置](visual.config) 摘要以及四个 ZIP 的大小和 SHA-256。模型下载使用另一份 [manifest.json](manifest.json)。

针对 Android Default 和桌面的精简版运行库构建：

- GitHub 开发和发布构建通过 `ORG_GRADLE_PROJECT_mangaVisionPrebuilt=true` 为 Android Default（arm64-v8a）、Linux x86_64、Windows x86_64 和 macOS arm64 复用预编译 SDK。校验失败时停止构建，避免悄悄切换到耗时的源码构建。
- 本地默认从源码编译，需要加速时传入 `-PmangaVisionPrebuilt=true`。第一次使用需要联网，后续按摘要复用 `build/manga-vision/sdk/` 中的原始 ZIP，每次解包前重新校验。
- 预编译与源码两条路径均需项目 JDK、Python 3.10 以上、CMake 和 Ninja（Windows 使用带 C++ 工具的 Visual Studio）。预编译路径需 curl，源码路径还需 Git、venv 和 CMake 3.28 以上。Android Default 使用项目指定的 NDK 28.2.13676358，macOS 需要 Xcode。可通过 `-PmangaVisionPython=/path/to/python3` 指定解释器，通过 `PIPIXIV_VISION_JOBS` 限制原生编译并发。

```sh
./gradlew :app:buildDebugMangaVision -PapplyFirebasePlugins=true -PmangaVisionPrebuilt=true
./gradlew :desktopApp:prepareAppResources :desktopApp:verifyDesktopNativeBundle -PmangaVisionPrebuilt=true
```

更新运行库时，先在独立仓库完成四个平台的 JNI 兼容性检查，审核后发布。在项目根目录执行下列命令，将示例版本替换为目标版本，确认清单中的上游提交、算子摘要与平台包后再提交。

```sh
mkdir -p build
gh release download v1.32.0-1 -R darriousliu/PiPixiv-ONNXRuntime -p manifest.json -O build/ort-manifest.json --clobber
cp build/ort-manifest.json native/manga-vision/runtime-lock.json
```

调整算子时同步核对主仓库、模型仓库和运行库仓库的 `visual.config`。仅改 `vision.cpp` 时无需重发 SDK。保留 `LocalModelManager.kt` 中模型要求的最低运行时版本，Android Default 与桌面端的当前可用版本由 Gradle 从 SDK 清单写入应用。

Android 两个变体均只打包 arm64-v8a；Default 的 JNI 和精简 ORT 动态库使用 16 KiB 页对齐，FOSS 复用官方 AAR 内的 arm64-v8a 动态库。桌面安装包只携带当前平台的运行库和第三方声明。iOS 通过 Core ML 编译本地模型，检测及编码优先交由系统调度，解码优先在 CPU 上执行。每个文本框新建解码状态。内存告警或连续闲置两分钟时回收会话。

## 更新模型版本

模型转换、上游更新检查和许可审核见 [PiPixiv-Models](https://github.com/darriousliu/PiPixiv-Models)。应用 CI 不下载权重、不转换模型，也不发布模型附件。

1. 审核模型 Release 的来源、识别效果和运行时兼容性。草稿仅供测试，将配套清单的 tag 置空后可导入草稿附件。
2. [清单更新工作流](../../.github/workflows/update-manga-manifest.yml) 每周检查公开稳定版本，基于 develop 创建候选分支并尝试发起草稿 PR。仓库禁止机器人提 PR 时，可通过运行摘要中的对比链接审核。也可在正式发布后运行 `python3 scripts/update_manga_models.py v1.0.0`，将示例标签换成目标版本。脚本核对公开附件、词表和算子配置，不修改模型文件。检查清单差异后提交。
3. [兼容清单](compatible.json) 第一项保留自带词表的完整本地包。确认旧版本仍兼容时，可追加旧版完整发布清单。应用仅在重启复核已安装文件时接受这些旧摘要，且要求词表与当前版本一致。新下载始终按当前清单校验。
4. 运行 `./gradlew :common:repository:jvmTest -PcomposePreview=true --tests '*LocalModelManagerTest'`，并在目标平台验证导入、下载和识别。若需回退，恢复已验证的清单并重新构建应用。
