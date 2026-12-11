package com.mrl.pixiv.common.data.translation

import kotlinx.serialization.Serializable

/** 端侧按需下载模型的业务类型。 */
@Serializable
enum class LocalModelKind {
    /** 漫画气泡与文本区域检测器（如 ogkalu/comic-text-and-bubble-detector）。 */
    MANGA_DETECTOR,

    /** 日漫竖排/手写字体 OCR 识别模型（如 kha-white/manga-ocr-base）。 */
    MANGA_OCR,

    /** 跨平台离线文本翻译模型（阶段 4 按 0a 盲测结果落地）。 */
    OFFLINE_NMT,
}

/** 端侧推理运行时与模型封装格式。 */
@Serializable
enum class LocalModelRuntimeFormat {
    /** 源码裁剪的 ONNX Runtime Minimal Build（`.ort` 格式，算子集与运行时版本强关联）。 */
    ORT_MINIMAL,

    /** 轻量开源推理引擎 MNN（Apache-2.0）。 */
    MNN,

    /** 轻量开源推理引擎 ncnn（BSD-3）。 */
    NCNN,

    /** iOS 零包体系统框架 Core ML（`.mlpackage`，设备端按需编译 `.mlmodelc`）。 */
    CORE_ML_PACKAGE,

    /** 开源量化权重 GGUF（供轻量端侧 SLM 使用）。 */
    GGUF,

    /** 操作系统内置能力（如 iOS Apple Vision / Apple Translation，零模型下载）。 */
    SYSTEM_NATIVE,
}

/** 单个可按需下载端侧模型的清单声明。 */
@Serializable
data class LocalModelSpec(
    val id: String,
    val kind: LocalModelKind,
    val displayName: String,
    val version: String,
    val runtimeFormat: LocalModelRuntimeFormat,
    /** 运行该模型所需的最低客户端端侧运行时版本（避免精简 ORT 算子不兼容崩溃）。 */
    val minRuntimeVersion: String,
    val sizeBytes: Long,
    /** 完整文件小写十六进制 SHA-256 校验摘要；为空时仅允许内置或开发占位规格。 */
    val sha256: String,
    val fileName: String,
    val primaryUrl: String,
    val mirrorUrl: String = "",
    val license: String = "Apache-2.0",
)

/** 当前平台可用的端侧推理运行时信息。 */
@Serializable
data class LocalModelRuntimeInfo(
    val supportedFormats: Set<LocalModelRuntimeFormat>,
    val runtimeVersion: String,
    val runtimeDisplayName: String,
)

/** 单个本地模型在当前设备上的安装与下载状态。 */
sealed interface LocalModelInstallState {
    data object NotInstalled : LocalModelInstallState

    data class Downloading(
        val bytesRead: Long,
        val totalBytes: Long,
    ) : LocalModelInstallState {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }

    data object Verifying : LocalModelInstallState

    data class Installed(
        val localPath: String,
        val installedVersion: String,
        val sizeBytes: Long,
    ) : LocalModelInstallState

    /** 当前应用内置推理运行时版本低于模型清单声明的 `minRuntimeVersion` 或格式未内置。 */
    data class IncompatibleRuntime(
        val requiredVersion: String,
        val currentVersion: String,
        val requiredFormat: LocalModelRuntimeFormat,
    ) : LocalModelInstallState

    data class Failed(
        val message: String,
    ) : LocalModelInstallState
}

/** 比较 `major.minor.patch` 语义化版本号（返回负数表示 lhs < rhs）。 */
fun compareLocalRuntimeVersion(lhs: String, rhs: String): Int {
    val a = lhs.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
    val b = rhs.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
    val maxLen = maxOf(a.size, b.size)
    for (i in 0 until maxLen) {
        val diff = (a.getOrElse(i) { 0 }) - (b.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}
