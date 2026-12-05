buildscript {

}// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("pixiv.koin-release-sorting")
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.ktorfit) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.build.konfig) apply false
    alias(libs.plugins.composeHotReload) apply false
    alias(libs.plugins.nucleus) apply false
    alias(libs.plugins.sentry.android) apply false
    alias(libs.plugins.sentry.kmp) apply false
    alias(libs.plugins.hotswan.compiler) apply false
}

// HotSwan 需在各 Compose 模块自身配置时应用。开启按需配置或并行同步后，模块可能先于 app 完成配置，
// app 再向其传播插件会晚于 AGP 的变体回调而导致构建失败。预览构建与 app 模块保持一致，不应用插件。
// 桌面端 JVM 编译不插桩（见 gradle.properties 的 hotswan.desktopEnabled），Nucleus 启动时不会初始化 HotSwan 运行时。
// hotSwanEnabled 为 false 时整体不应用（见 gradle.properties 中的兼容性说明）。
if (providers.gradleProperty("hotSwanEnabled").orNull == "true" &&
    providers.gradleProperty("composePreview").orNull != "true"
) {
    val hotswanPluginId = libs.plugins.hotswan.compiler.get().pluginId
    subprojects {
        plugins.withId("org.jetbrains.kotlin.plugin.compose") {
            pluginManager.apply(hotswanPluginId)
        }
    }
}
