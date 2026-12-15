package com.mrl.pixiv.common.repository.model

import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cValue
import platform.Foundation.NSOperatingSystemVersion
import platform.Foundation.NSProcessInfo

/** 检查当前系统是否至少为 iOS 26.0（支持面向日漫竖排的 `RecognizeDocumentsRequest`）。 */
@OptIn(ExperimentalForeignApi::class)
private fun isDocumentVisionSupported(): Boolean =
    NSProcessInfo.processInfo.isOperatingSystemAtLeastVersion(
        cValue<NSOperatingSystemVersion> {
            majorVersion = 26
            minorVersion = 0
            patchVersion = 0
        }
    )

internal actual fun platformLocalModelRuntimeInfo(): LocalModelRuntimeInfo =
    if (isDocumentVisionSupported()) {
        LocalModelRuntimeInfo(
            supportedFormats = setOf(
                LocalModelRuntimeFormat.SYSTEM_NATIVE,
                LocalModelRuntimeFormat.CORE_ML_PACKAGE,
            ),
            runtimeVersion = "1.0.0",
            runtimeDisplayName = "Apple Vision / Core ML",
        )
    } else {
        LocalModelRuntimeInfo(
            supportedFormats = setOf(LocalModelRuntimeFormat.CORE_ML_PACKAGE),
            runtimeVersion = "1.0.0",
            runtimeDisplayName = "Core ML",
        )
    }
