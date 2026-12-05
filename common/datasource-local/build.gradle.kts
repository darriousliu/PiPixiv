plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.common.datasource.local"
    }
    sourceSets {
        commonMain.dependencies {
            // Serialization
            implementation(libs.bundles.kotlinx.serialization)
            // Room
            api(libs.androidx.room3.runtime)
            implementation(libs.androidx.sqlite.bundled)
            // FileKit
            implementation(libs.filekit.core)
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation(project.dependencies.platform(libs.kotlinx.coroutines.bom))
            implementation(libs.kotlinx.coroutines.test)
        }
    }

}

dependencies {
    kspAndroid(libs.androidx.room3.compiler)
    kspIosArm64(libs.androidx.room3.compiler)
    kspIosSimulatorArm64(libs.androidx.room3.compiler)
    kspJvm(libs.androidx.room3.compiler)
}
