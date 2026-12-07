package com.mrl.pixiv.common.coroutine

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

actual object AppForegroundState {
    private val foreground = MutableStateFlow(false)
    actual val isForeground: StateFlow<Boolean> = foreground.asStateFlow()

    init {
        CoroutineScope(Dispatchers.Main.immediate).launch {
            val lifecycle = ProcessLifecycleOwner.get().lifecycle
            foreground.value = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    foreground.value = true
                }

                override fun onStop(owner: LifecycleOwner) {
                    foreground.value = false
                }
            })
        }
    }
}
