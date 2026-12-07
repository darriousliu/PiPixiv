package com.mrl.pixiv.common.coroutine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

actual object AppForegroundState {
    actual val isForeground: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()
}
