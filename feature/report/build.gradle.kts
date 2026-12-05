plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.report"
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
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        jvmTest.dependencies {
            implementation(project(":common:network"))
            implementation(libs.kotlinx.ktor.client.mock)
            implementation(libs.kotlinx.ktor.client.content.negotiation)
            implementation(libs.kotlinx.ktor.serialization.kotlinx.json)
        }
    }
}
