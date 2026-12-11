package com.mrl.pixiv.common.repository.offline

/** Desktop 端在阶段 2 主打本机 Ollama / llama-server 预设，端侧内置离线引擎待阶段 4 接入。 */
internal actual fun createPlatformOfflineTextTranslator(): OfflineTextTranslator =
    UnavailableOfflineTextTranslator
