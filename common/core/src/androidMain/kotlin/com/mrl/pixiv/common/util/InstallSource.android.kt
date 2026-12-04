package com.mrl.pixiv.common.util

import android.os.Build

actual fun installerPackageName(): String? = runCatching {
    val context = AppUtil.appContext
    val packageManager = context.packageManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        packageManager.getInstallSourceInfo(context.packageName).installingPackageName
    } else {
        @Suppress("DEPRECATION")
        packageManager.getInstallerPackageName(context.packageName)
    }
}.getOrNull()
