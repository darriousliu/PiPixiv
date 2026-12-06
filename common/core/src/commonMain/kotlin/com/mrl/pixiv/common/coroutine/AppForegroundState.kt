package com.mrl.pixiv.common.coroutine

import kotlinx.coroutines.flow.StateFlow

expect object AppForegroundState {
    val isForeground: StateFlow<Boolean>
}
