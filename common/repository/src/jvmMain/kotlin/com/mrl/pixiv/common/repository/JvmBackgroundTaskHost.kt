package com.mrl.pixiv.common.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koin.core.annotation.Single

@Single
class JvmBackgroundTaskHost : BackgroundTaskHost {
    override val keepAliveActive = MutableStateFlow(false).asStateFlow()

    override suspend fun <T> runGuarded(name: String, block: suspend () -> T): T {
        return block()
    }
}
