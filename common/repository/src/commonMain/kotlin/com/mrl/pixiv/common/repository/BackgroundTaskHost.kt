package com.mrl.pixiv.common.repository

import kotlinx.coroutines.flow.StateFlow

/**
 * 提供翻译后台保活状态，并为用户发起的短任务申请系统后台时间。
 */
interface BackgroundTaskHost {
    val keepAliveActive: StateFlow<Boolean>

    /** 在系统允许的范围内保护一段用户发起的短任务，结果和异常原样返回。 */
    suspend fun <T> runGuarded(name: String, block: suspend () -> T): T
}
