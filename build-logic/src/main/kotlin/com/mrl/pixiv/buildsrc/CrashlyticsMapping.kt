package com.mrl.pixiv.buildsrc

import com.android.build.api.dsl.ApplicationBuildType
import org.gradle.api.plugins.ExtensionAware

/**
 * 按配置开关控制 Firebase Crashlytics 的混淆映射上传。
 * 通过扩展名动态设置，避免在应用脚本中引入对 Crashlytics 插件类的硬依赖而影响 FOSS 裁剪构建。
 */
fun ApplicationBuildType.configureCrashlyticsMappingUpload(enabled: Boolean) {
    val extension = (this as? ExtensionAware)?.extensions?.findByName("firebaseCrashlytics") ?: return
    extension.javaClass
        .getMethod("setMappingFileUploadEnabled", Boolean::class.javaObjectType)
        .invoke(extension, enabled)
}
