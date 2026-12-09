plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.login"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.koin.compose.viewmodel)
            implementation(project(":lib_strings"))
            implementation(project(":common:data"))
            implementation(project(":common:repository"))
            implementation(project(":common:network"))
            implementation(project(":common:ui"))
            implementation(project(":common:core"))
            implementation(project(":common:icons"))

            // Navigation3
            implementation(libs.compose.androidx.navigation3.runtime)
            implementation(libs.compose.webview.multiplatform.get().copy()) {
                // composewebview 仍依赖 Nucleus 2.x 的窗口模块，3.0 已改名为 window-runtime / window-core。
                exclude(group = "dev.nucleusframework", module = "nucleus.decorated-window-tao")
                exclude(group = "dev.nucleusframework", module = "nucleus.decorated-window-core")
            }
            implementation(libs.okio)
            implementation(libs.kotlinx.ktor.client.core)
            implementation(libs.kotlinx.ktor.client.content.negotiation)
            implementation(libs.kotlinx.ktor.serialization.kotlinx.json)
            implementation(libs.mp.stools)
            implementation(libs.html.converter)
        }

        androidMain.dependencies {
            implementation(libs.androidx.webkit)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmMain.dependencies {
            implementation(libs.filekit.core)
        }
    }
}
