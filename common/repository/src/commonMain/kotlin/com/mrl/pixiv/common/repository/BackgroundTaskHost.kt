package com.mrl.pixiv.common.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koin.core.annotation.Single

/**
 * 提供系统保活的生效状态。阶段 1 全平台使用空实现，阶段 2、3 由平台实现前台服务或继续处理任务。
 */
interface BackgroundTaskHost {
    val keepAliveActive: StateFlow<Boolean>
}

private object EmptyBackgroundTaskHost : BackgroundTaskHost {
    override val keepAliveActive: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
}

@Single
fun provideBackgroundTaskHost(): BackgroundTaskHost = EmptyBackgroundTaskHost
