package com.mrl.pixiv.common.repository

import kotlinx.coroutines.flow.StateFlow

/**
 * 提供系统保活的生效状态。Android 由前台服务实现，iOS 在阶段 3 接入系统后台任务，桌面使用空实现。
 */
interface BackgroundTaskHost {
    val keepAliveActive: StateFlow<Boolean>
}
