@file:OptIn(
    org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl::class,
)

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.composeMultiplatform)
}

val platformApiDependency = dependencies.project(":common:platform-api")

kotlin {
    jvmToolchain(25)

    iosArm64()
    iosSimulatorArm64()

    swiftExport {
        moduleName = "PiPixivKit"
        flattenPackage = "com.mrl.pixiv.ios"

        export(platformApiDependency) {
            moduleName = "PiPixivPlatform"
            flattenPackage = "com.mrl.pixiv.common"
        }
    }

    sourceSets {
        iosMain.dependencies {
            implementation(project(":composeApp"))
            api(project(":common:platform-api"))
        }
    }
}
