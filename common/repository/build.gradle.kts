import com.codingfeline.buildkonfig.compiler.FieldSpec
import java.security.MessageDigest

plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.build.konfig)
}

val useOfficialAndroidOrt = project.findProperty("applyFirebasePlugins") != "true"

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
            implementation(libs.kotlinx.datetime)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(project.dependencies.platform(libs.kotlinx.coroutines.bom))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.ktor.client.mock)
        }

        jvmMain.dependencies {
            implementation(libs.pipixiv.onnxruntime.jvm)
        }

        jvmTest.dependencies {
            implementation(libs.compose.jetbrains.ui.test)
            runtimeOnly(
                when {
                    System.getProperty("os.name") == "Mac OS X" -> libs.pipixiv.onnxruntime.nativelib.macos.arm64
                    System.getProperty("os.name").startsWith("Windows") -> libs.pipixiv.onnxruntime.nativelib.windows.x8664
                    else -> libs.pipixiv.onnxruntime.nativelib.linux.x8664
                }
            )
        }

        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
            // WorkManager
            implementation(libs.bundles.androidx.workmanager)
            if (useOfficialAndroidOrt) {
                implementation(libs.onnxruntime.android)
            } else {
                implementation(libs.pipixiv.onnxruntime.android)
            }
        }
    }
}

// 清单随源码锁定，各平台构建只读本地文件。
buildkonfig {
    packageName = "com.mrl.pixiv.common.repository.model"
    val vision = rootProject.layout.projectDirectory.dir("native/manga-vision")
    val manifest = providers.fileContents(vision.file("manifest.json")).asText.get()
    val compatible = providers.fileContents(vision.file("compatible.json")).asText.get()
    val ortVersion = libs.versions.pipixiv.onnxruntime.get()
        .substringBefore("-")
        .split(".")
        .take(3)
        .joinToString(".")
    val config = providers.fileContents(vision.file("visual.config")).asText.get()
        .replace("\r\n", "\n").encodeToByteArray()
    val digest = MessageDigest.getInstance("SHA-256").digest(config).joinToString("") { "%02x".format(it) }
    defaultConfigs {
        buildConfigField(FieldSpec.Type.STRING, "ortVersion", ortVersion)
        buildConfigField(FieldSpec.Type.STRING, "androidFossOrtVersion", libs.versions.onnxruntime.get())
        buildConfigField(FieldSpec.Type.BOOLEAN, "useOfficialAndroidOrt", useOfficialAndroidOrt.toString())
        buildConfigField(FieldSpec.Type.STRING, "modelManifest", manifest)
        buildConfigField(FieldSpec.Type.STRING, "compatibleManifests", compatible)
        buildConfigField(FieldSpec.Type.STRING, "runtimeConfigSha256", digest)
    }
}

tasks.matching { it.name.startsWith("ksp") }.configureEach {
    dependsOn("generateBuildKonfig")
}
