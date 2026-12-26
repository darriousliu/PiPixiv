plugins {
    id("pixiv.multiplatform.compose")
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.image.preview"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":lib_strings"))
            implementation(project(":common:core"))
            implementation(project(":common:data"))
            implementation(project(":common:icons"))
            implementation(project(":common:repository"))
            implementation(project(":common:ui"))
            implementation(libs.koin.compose)

            // Coil3
            implementation(project.dependencies.platform(libs.coil3.bom))
            implementation(libs.bundles.coil3)
            implementation(libs.zoomimage.compose.coil3)
            // Navigation3
            implementation(libs.bundles.compose.navigation3)
            // FileKit
            implementation(libs.filekit.core)
            implementation(libs.filekit.dialogs)
            implementation(libs.filekit.dialogs.compose)
        }

        androidMain.dependencies {
            // Navigation3
            implementation(libs.bundles.compose.navigation3.android)
        }

        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.compose.jetbrains.ui.test)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
