plugins {
    id("pixiv.multiplatform")
    id("pixiv.koin-annotations")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.common.ai"
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        val androidJvmMain = create("androidJvmMain") {
            dependsOn(commonMain.get())
        }
        androidMain.get().dependsOn(androidJvmMain)
        jvmMain.get().dependsOn(androidJvmMain)

        commonMain.dependencies {
            implementation(project(":common:data"))
            implementation(project(":common:network"))

            // Serialization
            implementation(libs.bundles.kotlinx.serialization)
            // Ktor
            implementation(libs.bundles.kotlinx.ktor)
        }
        androidJvmMain.dependencies {
            implementation(project.dependencies.platform(libs.okhttp.bom))
            implementation(libs.okhttp)
            implementation(libs.kotlinx.ktor.client.okhttp)
        }
        androidMain.dependencies {
            implementation(project(":common:core"))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.ktor.client.mock)
        }
    }
}
