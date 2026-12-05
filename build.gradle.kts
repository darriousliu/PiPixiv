buildscript {
    // apply false 仍会解析插件。发布流水线传入 -Pdebug=false，离线预览也无需加载 HotSwan。
    if (providers.gradleProperty("debug").orNull == "true" &&
        providers.gradleProperty("hotSwanEnabled").orNull == "true" &&
        providers.gradleProperty("composePreview").orNull != "true"
    ) {
        dependencies {
            classpath(libs.hotswan.gradlePlugin)
        }

        // 在各模块应用 Compose 时启用插桩，避免并行配置时由 app 补装插件错过 AGP 的变体回调。
        subprojects {
            plugins.withId("org.jetbrains.kotlin.plugin.compose") {
                pluginManager.apply("com.github.skydoves.compose.hotswan.compiler")
            }
        }
    }
}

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
}
