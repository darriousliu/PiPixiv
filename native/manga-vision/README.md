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

Android 和桌面共用 [JNI 推理实现](vision.cpp)，按 [精简算子配置](visual.config) 从锁定的 [ONNX Runtime 1.32.0](https://github.com/microsoft/onnxruntime/tree/fab30a46491a40f5e4c968b80e8a59acbbb91b53) 构建，版本信息见 [build.py](build.py)。首次打包需要联网获取源码及构建依赖，缓存位于根目录的 `build/manga-vision`。

准备 Git、项目 JDK、Python 3.10 以上及 venv、CMake 3.28 以上和 Ninja。Android 使用项目配置的 NDK 28.2.13676358，macOS 使用 Xcode，Windows 需安装含 C++ 工具的 Visual Studio。使用 `-PmangaVisionPython=/path/to/python3` 指定解释器，设置 `PIPIXIV_VISION_JOBS` 可调整原生编译并发。

```sh
./gradlew :app:buildDebugMangaVision
./gradlew :desktopApp:prepareAppResources :desktopApp:verifyDesktopNativeBundle
```

Android 只打包 arm64-v8a，JNI 和 ORT 动态库使用 16 KiB 页对齐。桌面安装包只携带当前平台的运行库和第三方声明。iOS 通过 Core ML 编译本地模型，检测及编码优先交由系统调度，解码优先在 CPU 上执行。每个文本框新建解码状态。内存告警或连续闲置两分钟时回收会话。

## 更新模型版本

模型转换、上游更新检查和许可审核见 [PiPixiv-Models](https://github.com/darriousliu/PiPixiv-Models)。应用 CI 不下载权重、不转换模型，也不发布模型附件。

1. 审核模型 Release 的来源、识别效果和运行时兼容性。草稿仅供测试，将配套清单的 tag 置空后可导入草稿附件。
2. [清单更新工作流](../../.github/workflows/update-manga-manifest.yml) 每周检查公开稳定版本，基于 develop 创建候选分支并尝试发起草稿 PR。仓库禁止机器人提 PR 时，可通过运行摘要中的对比链接审核。也可在正式发布后运行 `python3 scripts/update_manga_models.py v1.0.0`，将示例标签换成目标版本。脚本核对公开附件、词表和算子配置，不修改模型文件。检查清单差异后提交。
3. [兼容清单](compatible.json) 第一项保留自带词表的完整本地包。确认旧版本仍兼容时，可追加旧版完整发布清单。应用仅在重启复核已安装文件时接受这些旧摘要，且要求词表与当前版本一致。新下载始终按当前清单校验。
4. 运行 `./gradlew :common:repository:jvmTest -PcomposePreview=true --tests '*LocalModelManagerTest'`，并在目标平台验证导入、下载和识别。若需回退，恢复已验证的清单并重新构建应用。
