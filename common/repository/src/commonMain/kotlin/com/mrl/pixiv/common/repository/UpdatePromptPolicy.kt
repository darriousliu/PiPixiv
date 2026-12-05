package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.util.installerPackageName

// 这些商店会自己提示更新，F-Droid 上架通常也比 GitHub Release 晚几天，由它们安装时只显示红点。
private val storeInstallers = setOf(
    "org.fdroid.fdroid",
    "org.fdroid.basic",
    "com.looker.droidify",
    "com.machiav3lli.fdroid",
    "dev.imranr.obtainium",
    "dev.imranr.obtainium.fdroid",
)

internal fun isStoreInstaller(installer: String?): Boolean = installer in storeInstallers

/** 是否在启动时自动弹出更新弹窗；手动检查更新不受影响。 */
fun isAutoUpdatePromptAllowed(): Boolean = !isStoreInstaller(installerPackageName())
