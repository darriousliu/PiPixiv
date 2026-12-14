package com.mrl.pixiv.common.util

import androidx.compose.runtime.Composable

/**
 * 监听设备当前电量百分比（0–100）；桌面端或无法读取时返回 `null`。
 */
@Composable
expect fun rememberBatteryLevelPercent(enabled: Boolean): Int?
