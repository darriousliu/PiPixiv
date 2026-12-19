plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.community"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.koin.compose.viewmodel)
            implementation(project(":lib_strings"))
            implementation(project(":common:data"))
            implementation(project(":common:repository"))
            implementation(project(":common:ui"))
            implementation(project(":common:core"))
            implementation(project(":common:icons"))
            implementation(libs.bundles.androidx.paging)
            implementation(libs.html.converter)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(libs.compose.jetbrains.ui.test)
        }
    }
}
