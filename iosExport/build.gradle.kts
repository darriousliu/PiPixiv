import org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl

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

    // Kotlin 2.5 起使用 export { swift { } }；直接声明的 api 依赖会自动导出，无需再逐个 export()
    export {
        @OptIn(ExperimentalSwiftExportDsl::class)
        swift {
            moduleName = "PiPixivKit"
            rootPackage = "com.mrl.pixiv.ios"

            // 注册 Xcode 构建阶段调用的 embedSwiftExportForXcode 任务
            xcodeIntegration {
                configure(platformApiDependency) {
                    moduleName = "PiPixivPlatform"
                    rootPackage = "com.mrl.pixiv.common"
                }
            }
        }
    }

    sourceSets {
        iosMain.dependencies {
            implementation(project(":composeApp"))
            api(project(":common:platform-api"))
        }
    }
}
