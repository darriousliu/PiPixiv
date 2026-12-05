plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.main"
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
            implementation(project(":feature:collection"))
            implementation(project(":feature:follow"))
            implementation(project(":feature:community"))
            implementation(project(":feature:manga"))
            implementation(project(":feature:novel"))

            // Paging
            implementation(libs.bundles.androidx.paging)
            // Coil3
            implementation(project.dependencies.platform(libs.coil3.bom))
            implementation(libs.bundles.coil3)
            implementation(libs.kotlinx.datetime)
            implementation(libs.html.converter)
            implementation(libs.miuix.blur)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.serialization.json)
        }

        jvmTest.dependencies {
            implementation(libs.compose.jetbrains.ui.test)
            implementation(libs.compose.jetbrains.navigation3.ui)
        }
    }
}
