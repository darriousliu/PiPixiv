package com.mrl.pixiv.common.repository

import kotlinx.coroutines.flow.StateFlow

/**
 * 提供系统保活的生效状态，供稍后读判断能否在后台领取下一项。
 */
interface BackgroundTaskHost {
    val keepAliveActive: StateFlow<Boolean>
}
