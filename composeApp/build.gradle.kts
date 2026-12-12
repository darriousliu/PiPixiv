import io.sentry.kotlin.multiplatform.gradle.AppleDependencyProvider
import io.sentry.kotlin.multiplatform.gradle.SentryExtension
import java.nio.file.Files
import java.nio.file.StandardCopyOption

plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
    alias(libs.plugins.kotlin.serialization)
}

if (findProperty("applyFirebasePlugins") == "true") {
    pluginManager.apply(libs.plugins.sentry.kmp.get().pluginId)
    extensions.configure<SentryExtension> {
        // Sentry Cocoa 已由 Xcode 的 SwiftPM 管理，保留原生链接并关闭重复安装。
        autoInstall.apple.provider.set(AppleDependencyProvider.NONE)
    }
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.multiplatform"
    }

    iosArm64()
    iosSimulatorArm64()

    jvm()

    sourceSets {
        commonMain {
            dependencies {
                implementation(project(":lib_strings"))
                implementation(libs.koin.compose.viewmodel)
                implementation(project(":common:ai"))
                implementation(project(":common:data"))
                implementation(project(":common:datasource-local"))
                implementation(project(":common:network"))
                implementation(project(":common:repository"))
                implementation(project(":common:ui"))
                implementation(project(":common:icons"))
                implementation(project(":common:core"))
                rootDir.resolve("feature").listFiles()?.filter { it.isDirectory }?.forEach {
                    implementation(project(":feature:${it.name}"))
                }
                implementation(libs.bundles.compose.navigation3)
                // Coil3
                implementation(project.dependencies.platform(libs.coil3.bom))
                implementation(libs.bundles.coil3)
                // FileKit
                implementation(libs.filekit.core)
                // MMKV
                implementation(libs.mmkv.kotlin)
                implementation(libs.kotlinx.serialization.json)
            }
        }
        androidMain {
            dependencies {
                // Navigation3
                implementation(libs.bundles.compose.navigation3.android)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest {
            resources.srcDir(project(":common:datasource-local").file("src/jvmTest/resources"))
            dependencies {
                implementation(libs.compose.jetbrains.ui.test)
                implementation(libs.androidx.sqlite.bundled)
                implementation(libs.kotlinx.ktor.client.mock)
                implementation(libs.kotlinx.ktor.client.content.negotiation)
                implementation(libs.kotlinx.ktor.serialization.kotlinx.json)
                runtimeOnly(when {
                    System.getProperty("os.name") == "Mac OS X" -> libs.mmkv.kotlin.nativelib.macos
                    System.getProperty("os.name").startsWith("Windows") -> libs.mmkv.kotlin.nativelib.windows
                    else -> libs.mmkv.kotlin.nativelib.linux
                })
            }
        }
        iosMain {
            dependencies {

            }
        }
    }
}

fun ipaArguments(
    destination: String = "generic/platform=iOS",
    sdk: String = "iphoneos",
): Array<String> {
    return arrayOf(
        "xcodebuild",
        "-project", "PiPixiv.xcodeproj",
        "-scheme", "PiPixiv",
        "-destination", destination,
        "-sdk", sdk,
        "CODE_SIGNING_ALLOWED=NO",
        "CODE_SIGNING_REQUIRED=NO",
    )
}

@CacheableTask
abstract class BuildIpaTask : DefaultTask() {

    /* -------------------------------------------------------------
     * Inputs / outputs
     * ----------------------------------------------------------- */

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val archiveDir: DirectoryProperty

    @get:OutputFile
    abstract val outputIpa: RegularFileProperty

    /* -------------------------------------------------------------
     * Services (injected)
     * ----------------------------------------------------------- */

    @get:Inject
    abstract val execOperations: ExecOperations

    @get:Inject
    abstract val fileSystemOperations: FileSystemOperations

    /* -------------------------------------------------------------
     * Action
     * ----------------------------------------------------------- */

    @TaskAction
    fun buildIpa() {
        // 1. Locate the .app inside the .xcarchive
        val appDir = archiveDir.get().asFile.resolve("Products/Applications/PiPixiv.app")
        if (!appDir.exists())
            throw GradleException("Could not find PiPixiv.app in archive at: ${appDir.absolutePath}")

        // 每次从本次归档重新生成 Payload 和 ZIP，保留主程序及动态库的可执行权限。
        val payloadDir = File(temporaryDir, "Payload")
        val destApp = File(payloadDir, appDir.name)
        val zipFile = File(temporaryDir, "PiPixiv.zip")
        fileSystemOperations.delete { delete(payloadDir, zipFile) }
        execOperations.exec {
            commandLine("ditto", "--norsrc", appDir.absolutePath, destApp.absolutePath)
        }

        // 3. Inject placeholder (ad‑hoc) code signature so AltStore / SideStore accept it
        logger.lifecycle("[IPA] Ad‑hoc signing ${destApp.name} …")
        execOperations.exec {
            commandLine(
                "codesign", "--force", "--deep", "--sign", "-", "--timestamp=none",
                destApp.absolutePath,
            )
        }

        // 4. Zip Payload ⇒ .ipa using the system `zip` command
        //
        //    -r : recurse into directories
        //    -y : store symbolic links as the link instead of the referenced file
        //
        // The working directory is the temporary folder so the archive
        // has a top‑level "Payload/" directory (required for .ipa files).
        execOperations.exec {
            workingDir(temporaryDir)
            commandLine("zip", "-q", "-r", "-y", zipFile.absolutePath, "Payload")
        }

        // 仅在签名、压缩成功后替换上一份安装包。
        val output = outputIpa.get().asFile
        output.parentFile.mkdirs()
        Files.move(zipFile.toPath(), output.toPath(), StandardCopyOption.REPLACE_EXISTING)

        logger.lifecycle("[IPA] Created ad‑hoc‑signed IPA at: ${outputIpa.get().asFile.absolutePath}")
    }
}

fun registerIpaBuild(variant: String, fastLink: Boolean) {
    val output = layout.buildDirectory.dir("archives/${variant.lowercase()}")
    val archive = output.map { it.dir("PiPixiv.xcarchive") }
    val archiveTask = tasks.register("build${variant}Archive", Exec::class) {
        group = "build"
        description = "Archive the iOS app for $variant"
        workingDir(rootDir.resolve("iosApp"))
        outputs.dir(archive)
        // 交给 Xcode 和内层 Gradle 判断哪些源文件发生了变动，不能仅凭旧归档跳过构建。
        outputs.upToDateWhen { false }
        commandLine(
            *ipaArguments(),
            "archive",
            "-configuration", "Release",
            "-archivePath", archive.get().asFile.absolutePath,
            "PIPIXIV_FAST_IPA=${if (fastLink) "YES" else "NO"}",
        )
        if (fastLink) {
            // 开发包不生成和上传 dSYM，本地执行时也不继承开发者的上传凭据。
            environment("SENTRY_AUTH_TOKEN", "")
            args("DEBUG_INFORMATION_FORMAT=dwarf")
        }
    }

    tasks.register("build${variant}Ipa", BuildIpaTask::class) {
        group = "build"
        description = "Package the $variant archive as an ad-hoc-signed IPA"
        archiveDir = archive
        outputIpa = output.map { it.file("PiPixiv.ipa") }
        dependsOn(archiveTask)
    }
}

registerIpaBuild("Release", fastLink = false)
registerIpaBuild("Development", fastLink = true)

tasks.named<Test>("jvmTest") {
    systemProperty("pipixiv.benchmark.dir", rootProject.layout.buildDirectory.get().asFile.absolutePath)
    testLogging.showStandardStreams = providers.environmentVariable("PIPIXIV_MIGRATION_BENCHMARK").orNull == "1"
}
