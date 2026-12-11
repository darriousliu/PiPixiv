package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.repository.model.LocalModelManager

internal actual fun createPlatformLocalMangaOcrEngine(
    modelManager: LocalModelManager,
): LocalMangaOcrEngine = UnavailableLocalMangaOcrEngine(engineId = "android-pending-stage-0b")
