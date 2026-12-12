# 漫画识别模型

漫画文字模式在设备上定位和识别日文，再把编号、文字、目标语言和可用的标题、标签发送给用户选择的在线翻译接口。只有明确选择在线识图后才发送图片。应用安装包不含模型权重。

## 安装

在「设置 → AI 翻译设置 → 漫画识别模型」中安装检测器和 OCR。两项通过校验后即可使用。iOS 未安装专用模型时使用系统 Vision。

| 平台 | 检测包 | 识别包 |
|---|---|---|
| Android arm64、桌面 | `manga-detector-ort-v1.zip` | `manga-ocr-ort-v1.zip` |
| iOS 18 及以上 | `manga-detector-coreml-v1.zip` | `manga-ocr-coreml-v1.zip` |

- 本地构建可用「导入模型包」分别选择两个 ZIP，无需解压。完整本地包内含词表，导入不联网。
- 正式标签构建还可点击「下载」。由应用从对应版本的 GitHub Release 获取转换后的计算图，从 [Manga OCR 固定提交](https://huggingface.co/kha-white/manga-ocr-base/blob/aa6573bd10b0d446cbf622e29c3e084914df9741/vocab.txt) 直接下载 24,072 字节的词表。导入从 Release 取得的 OCR 包时，若本机没有通过校验的词表，也需要联网获取。正式版同时接受源码清单中锁定的完整本地包。
- 应用分别核对字节数和 SHA-256。写入时先使用临时文件，成功后原子替换。应用重启会重新核验，模型和编译缓存不进入应用备份。删除模型不删除已翻译页面。
- 两种 ZIP 同名但摘要可能不同。请配合所装版本使用，切勿把普通 ONNX 文件改名为 ORT 文件。

## 构建运行库

Android 和桌面共用 [JNI 推理实现](vision.cpp)，按 [精简算子配置](visual.config) 从锁定的 [ONNX Runtime 1.32.0](https://github.com/microsoft/onnxruntime/tree/fab30a46491a40f5e4c968b80e8a59acbbb91b53) 构建，版本信息见 [build.py](build.py)。首次打包需要联网获取源码及构建依赖，缓存位于根目录的 `build/manga-vision`。

准备 Git、项目 JDK、Python 3.10 以上及 venv、CMake 3.28 以上和 Ninja。Android 使用项目配置的 NDK 28.2.13676358，macOS 使用 Xcode，Windows 需安装含 C++ 工具的 Visual Studio。使用 `-PmangaVisionPython=/path/to/python3` 指定解释器，设置 `PIPIXIV_VISION_JOBS` 可调整原生编译并发。

```sh
./gradlew :app:buildDebugMangaVision
./gradlew :desktopApp:prepareAppResources :desktopApp:verifyDesktopNativeBundle
```

Android 只打包 arm64-v8a，JNI 和 ORT 动态库使用 16 KiB 页对齐。桌面安装包只携带当前平台的运行库和第三方声明。iOS 通过 Core ML 编译本地模型，检测及编码优先交由系统调度，解码优先在 CPU 上执行。每个文本框新建解码状态。内存告警或连续闲置两分钟时回收会话。

## 生成与发布模型

在 Apple Silicon Mac 上使用 Python 3.12。脚本只读取 [模型锁定清单](models/model-lock.json) 中指定的 [检测器](https://huggingface.co/ogkalu/comic-text-and-bubble-detector) 和 [Manga OCR](https://huggingface.co/kha-white/manga-ocr-base) 源文件。两个模型卡均标注 Apache-2.0。模型包包含来源、转换说明和许可文本，发布前需复核上游授权及署名。

```sh
tools=native/manga-vision/models
work="$(mktemp -d)"
python3.12 -m venv "$work/env"
. "$work/env/bin/activate"
python -m pip install -r "$tools/requirements.txt"
python "$tools/fetch.py" "$work/sources"
export HF_HUB_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1
python "$tools/prepare_ort.py" "$work/sources" "$work/ort"
python "$tools/prepare_coreml.py" "$work/sources" "$work/coreml"
python "$tools/package.py" "$work/ort" "$work/coreml" "$work/local"
```

本地生成的四个 ZIP 和 `MangaModelCatalog.kt` 配套使用。相同权重重新导出后，序列化顺序和包内标识可能变化。若要替换本地支持的完整包，先验证识别结果，再把同批生成的 Kotlin 清单更新至 `common/repository/src/commonMain/kotlin/com/mrl/pixiv/common/repository/model/`。不要提交权重或 ZIP。

[正式构建](../../.github/workflows/release.yml) 仅在版本标签下执行模型转换。每次转换从社区获取固定源文件并验证，按上面的步骤导出，打包时额外传入 `--release-tag "$GITHUB_REF_NAME"`。生成的 `MangaModelRelease.kt` 仅覆盖该次各平台构建的工作副本，内含标签、词表地址和实际附件摘要，源码中的默认文件保持未发布状态。发布汇总再次比较标签、文件列表、包内条目、CRC、大小和摘要。在原有七个应用附件之外，草稿包含四个模型 ZIP。普通分支构建不生成公开模型附件。

在 [Dev Builds](../../.github/workflows/develop.yml) 手动勾选 `buildMangaModels`，或在推送的最后一条提交消息中加入 `[manga-models]`，即可复用正式转换流程。下载同次构建的 `manga-models` 并解压外层归档，在应用中导入对应平台的两个 ZIP。OCR 词表仍从社区获取，原有完整本地包仍可使用。此模式不创建标签或 Release，应用不显示版本下载入口。

可在本地演练标签打包与校验，不会创建或推送标签：

```sh
tag="v$(sed -n 's/^versionName=//p' gradle.properties)"
python "$tools/package.py" "$work/ort" "$work/coreml" "$work/release" --release-tag "$tag"
python "$tools/verify_release.py" "$work/release" "$work/release/MangaModelRelease.kt" "$tag"
```
