package com.mrl.pixiv.common.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import platform.UIKit.UIDevice
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

@Composable
actual fun rememberBatteryLevelPercent(enabled: Boolean): Int? {
    if (!enabled) return null
    var batteryPercent by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(Unit) {
        val device = UIDevice.currentDevice
        val previousMonitoring = device.batteryMonitoringEnabled
        device.batteryMonitoringEnabled = true
        batteryPercent = readIosBatteryPercent(device)
        onDispose {
            device.batteryMonitoringEnabled = previousMonitoring
        }
    }
    LaunchedEffect(Unit) {
        val device = UIDevice.currentDevice
        while (true) {
            batteryPercent = readIosBatteryPercent(device)
            delay(30.seconds)
        }
    }
    return batteryPercent
}

private fun readIosBatteryPercent(device: UIDevice): Int? {
    val level = device.batteryLevel
    return if (level in 0f..1f) (level * 100f).roundToInt().coerceIn(0, 100) else null
}
