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
            implementation(libs.nucleus.webview)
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
        jvmTest.dependencies {
            implementation(libs.compose.jetbrains.ui.test)
            implementation(libs.kotlinx.coroutines.swing)
        }
    }
}
