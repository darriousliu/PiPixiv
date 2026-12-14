import io.sentry.kotlin.multiplatform.gradle.AppleDependencyProvider
import io.sentry.kotlin.multiplatform.gradle.SentryExtension

plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
    alias(libs.plugins.kotlin.serialization)
}

if (findProperty("applyFirebasePlugins") == "true") {
    pluginManager.apply(libs.plugins.sentry.kmp.get().pluginId)
    extensions.configure<SentryExtension> {
        // Sentry Cocoa 已由 Xcode 的 SwiftPM 管理，保留原生链接并关闭重复安装。
        autoInstall.apple.provider.set(AppleDependencyProvider.NONE)
    }
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.multiplatform"
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(project(":lib_strings"))
                implementation(libs.koin.compose.viewmodel)
                implementation(project(":common:ai"))
                implementation(project(":common:data"))
                implementation(project(":common:datasource-local"))
                implementation(project(":common:network"))
                implementation(project(":common:repository"))
                implementation(project(":common:ui"))
                implementation(project(":common:icons"))
                implementation(project(":common:core"))
                rootDir.resolve("feature").listFiles()?.filter { it.isDirectory }?.forEach {
                    implementation(project(":feature:${it.name}"))
                }
                implementation(libs.bundles.compose.navigation3)
                // Coil3
                implementation(project.dependencies.platform(libs.coil3.bom))
                implementation(libs.bundles.coil3)
                // FileKit
                implementation(libs.filekit.core)
                // MMKV
                implementation(libs.mmkv.kotlin)
                implementation(libs.kotlinx.serialization.json)
            }
        }
        androidMain {
            dependencies {
                // Navigation3
                implementation(libs.bundles.compose.navigation3.android)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest {
            resources.srcDir(project(":common:datasource-local").file("src/jvmTest/resources"))
            dependencies {
                implementation(libs.compose.jetbrains.ui.test)
                implementation(libs.androidx.sqlite.bundled)
                implementation(libs.kotlinx.ktor.client.mock)
                implementation(libs.kotlinx.ktor.client.content.negotiation)
                implementation(libs.kotlinx.ktor.serialization.kotlinx.json)
                runtimeOnly(when {
                    System.getProperty("os.name") == "Mac OS X" -> libs.mmkv.kotlin.nativelib.macos
                    System.getProperty("os.name").startsWith("Windows") -> libs.mmkv.kotlin.nativelib.windows
                    else -> libs.mmkv.kotlin.nativelib.linux
                })
            }
        }
    }
}

tasks.named<Test>("jvmTest") {
    systemProperty("pipixiv.benchmark.dir", rootProject.layout.buildDirectory.get().asFile.absolutePath)
    testLogging.showStandardStreams = providers.environmentVariable("PIPIXIV_MIGRATION_BENCHMARK").orNull == "1"
}
