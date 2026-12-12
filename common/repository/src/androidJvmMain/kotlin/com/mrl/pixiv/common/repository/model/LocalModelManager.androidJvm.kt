package com.mrl.pixiv.common.repository.model

import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import com.mrl.pixiv.common.repository.manga.mangaOrtAvailable
import com.mrl.pixiv.common.repository.manga.mangaOrtRuntimeDisplayName
import com.mrl.pixiv.common.repository.manga.mangaOrtRuntimeVersion

internal actual fun platformLocalModelRuntimeInfo(): LocalModelRuntimeInfo =
    LocalModelRuntimeInfo(
        supportedFormats = if (mangaOrtAvailable) setOf(LocalModelRuntimeFormat.ORT_MINIMAL) else emptySet(),
        runtimeVersion = mangaOrtRuntimeVersion,
        runtimeDisplayName = mangaOrtRuntimeDisplayName,
    )
