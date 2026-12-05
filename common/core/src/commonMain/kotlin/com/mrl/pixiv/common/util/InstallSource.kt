package com.mrl.pixiv.common.util

/** 安装本应用的程序包名（如 F-Droid 客户端）；无法获取或非 Android 平台时为 null。 */
expect fun installerPackageName(): String?
