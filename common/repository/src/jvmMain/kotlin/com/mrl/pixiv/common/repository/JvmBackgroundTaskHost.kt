package com.mrl.pixiv.common.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koin.core.annotation.Single

@Single
class JvmBackgroundTaskHost : BackgroundTaskHost {
    override val keepAliveActive = MutableStateFlow(false).asStateFlow()
}
