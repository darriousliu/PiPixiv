package com.mrl.pixiv.buildsrc

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

internal fun KotlinMultiplatformAndroidLibraryTarget.configureKotlinMultiplatform() {
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    minSdk = 26

    withHostTest {}
    withDeviceTest {
        instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

internal fun KotlinMultiplatformExtension.commonDependencies() {
    val libs = project.extensions.getByType<VersionCatalogsExtension>().named("libs")
    sourceSets.apply {
        commonMain.dependencies {
            // Lifecycle
            implementation(libs.findBundle("compose-lifecycle").get())
            // Coroutines
            implementation(
                project.dependencies.platform(
                    libs.findLibrary("kotlinx-coroutines-bom").get()
                )
            )
            implementation(libs.findLibrary("kotlinx-coroutines-core").get())

            // Logger
            implementation(libs.findLibrary("kermit").get())
        }
        androidMain.dependencies {
            implementation(libs.findBundle("androidx").get())
            // Coroutines
            implementation(libs.findLibrary("kotlinx-coroutines-android").get())
        }
        iosMain.dependencies {

        }
        jvmMain.dependencies {
            // Coroutines
            implementation(libs.findLibrary("kotlinx-coroutines-swing").get())
        }
    }
}

internal fun KotlinMultiplatformExtension.composeDependencies() {
    val libs = project.extensions.getByType<VersionCatalogsExtension>().named("libs")
    sourceSets.apply {
        commonMain.dependencies {
            // Compose
            implementation(libs.findBundle("compose-baselibs").get())
            implementation(libs.findLibrary("compose-jetbrains-compose-resources").get())
            implementation(libs.findLibrary("compose-jetbrains-ui-tooling-preview").get())
            // KotlinX Collections Immutable
            implementation(libs.findLibrary("kotlinx-collections-immutable").get())
            // Toast
            implementation(libs.findLibrary("sonner").get())
        }
        androidMain.dependencies {
            implementation(libs.findBundle("compose-baselibs-android").get())
        }
        iosMain.dependencies {

        }
        jvmMain.dependencies {

        }
    }
}
