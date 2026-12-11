package com.mrl.pixiv.common.repository.model

import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo

internal actual fun platformLocalModelRuntimeInfo(): LocalModelRuntimeInfo =
    LocalModelRuntimeInfo(
        supportedFormats = emptySet(),
        runtimeVersion = "0.0.0",
        runtimeDisplayName = "Stage 0b Pending (arm64-v8a ORT Minimal / MNN)",
    )
