package com.mrl.pixiv.common.repository.model

import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo

internal actual fun platformLocalModelRuntimeInfo(): LocalModelRuntimeInfo =
    LocalModelRuntimeInfo(
        supportedFormats = setOf(
            LocalModelRuntimeFormat.SYSTEM_NATIVE,
            LocalModelRuntimeFormat.CORE_ML_PACKAGE,
        ),
        runtimeVersion = "1.0.0",
        runtimeDisplayName = "Apple Vision / Core ML",
    )
