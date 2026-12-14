package com.mrl.pixiv.common.util

/**
 * 解析端侧按需下载模型根目录绝对路径（确保不参与云备份）：
 * - Android：`context.noBackupFilesDir/ml_models`（绕开 Auto Backup 25 MB 上限）；
 * - iOS：`Application Support/ml_models` 并标记 `NSURLIsExcludedFromBackupKey = true`；
 * - Desktop：应用数据目录 `ml_models`。
 */
expect fun resolveLocalModelsRootDir(): String
