plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.common.repository"

        androidResources {
            enable = true
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        val androidJvmMain = create("androidJvmMain") {
            dependsOn(commonMain.get())
        }
        androidMain.get().dependsOn(androidJvmMain)
        jvmMain.get().dependsOn(androidJvmMain)

        commonMain.dependencies {
            implementation(project(":lib_strings"))
            implementation(project(":common:ai"))
            implementation(project(":common:data"))
            implementation(project(":common:network"))
            implementation(project(":common:datasource-local"))
            implementation(project(":common:datasource-remote"))
            implementation(project(":common:core"))

            // Paging
            implementation(libs.bundles.androidx.paging)
            // Serialization
            implementation(libs.bundles.kotlinx.serialization)
            // Ktor
            implementation(libs.bundles.kotlinx.ktor)

            // Coil
            implementation(project.dependencies.platform(libs.coil3.bom))
            implementation(libs.bundles.coil3)
            // GIF encoder
            implementation(libs.gifkt)
            implementation(libs.filekit.core)
            implementation(libs.okio)
            implementation(libs.kotlinx.atomicfu)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(project.dependencies.platform(libs.kotlinx.coroutines.bom))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.ktor.client.mock)
        }

        jvmTest.dependencies {
            implementation(libs.compose.jetbrains.ui.test)
        }

        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
            // WorkManager
            implementation(libs.bundles.androidx.workmanager)
        }
    }
}
