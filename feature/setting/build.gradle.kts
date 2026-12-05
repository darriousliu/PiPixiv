plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.setting"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.koin.compose.viewmodel)
            implementation(project(":lib_strings"))
            implementation(project(":common:ai"))
            implementation(project(":common:data"))
            implementation(project(":common:datasource-local"))
            implementation(project(":common:network"))
            implementation(project(":common:repository"))
            implementation(project(":common:ui"))
            implementation(project(":common:core"))
            implementation(project(":common:icons"))

            implementation(project.dependencies.platform(libs.coil3.bom))
            implementation(libs.bundles.coil3)
            implementation(libs.colorpicker)
            implementation(libs.compose.navigationevent.compose)
            // Destination 继承自 NavKey，Kotlin 2.5 起构造调用要求显式依赖其声明模块（KTLC-398）
            implementation(libs.compose.androidx.navigation3.runtime)

            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.okio)
            implementation(libs.androidx.room3.runtime)
            implementation(libs.html.converter)
            implementation(libs.bundles.filekit)
            implementation(libs.bundles.markdown)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            implementation(libs.compose.jetbrains.ui.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
