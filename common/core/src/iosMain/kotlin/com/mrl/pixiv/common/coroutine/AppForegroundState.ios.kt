package com.mrl.pixiv.common.coroutine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationState

actual object AppForegroundState {
    private val foreground = MutableStateFlow(false)
    actual val isForeground: StateFlow<Boolean> = foreground.asStateFlow()

    init {
        CoroutineScope(Dispatchers.Main.immediate).launch {
            foreground.value =
                UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateBackground
            val center = NSNotificationCenter.defaultCenter
            center.addObserverForName(
                name = UIApplicationDidBecomeActiveNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue,
            ) { _ -> foreground.value = true }
            center.addObserverForName(
                name = UIApplicationDidEnterBackgroundNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue,
            ) { _ -> foreground.value = false }
        }
    }
}
