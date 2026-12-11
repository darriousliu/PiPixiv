package com.mrl.pixiv.common.repository.offline

/** Android 端在阶段 2 暂未内置离线翻译模型，待阶段 4 接入跨平台开源离线引擎。 */
internal actual fun createPlatformOfflineTextTranslator(): OfflineTextTranslator =
    UnavailableOfflineTextTranslator
