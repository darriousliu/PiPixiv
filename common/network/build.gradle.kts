import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest
import java.io.File

plugins {
    id("pixiv.multiplatform")
    id("pixiv.koin-annotations")
    alias(libs.plugins.kotlin.serialization)
}

val liveEch = providers.environmentVariable("PIXIV_ECH_LIVE").orElse("0")

kotlin {
    android {
        namespace = "com.mrl.pixiv.common.network"
    }

    applyDefaultHierarchyTemplate()

    if (System.getProperty("os.name").startsWith("Mac")) {
        val rustTargets = mapOf(
            "iosArm64" to "aarch64-apple-ios",
            "iosSimulatorArm64" to "aarch64-apple-ios-sim",
        )
        val appleSdks = mapOf(
            "iosArm64" to "iphoneos",
            "iosSimulatorArm64" to "iphonesimulator",
        )
        val rustDir = layout.projectDirectory.dir("rust")
        val cargoHomeBin = File(System.getProperty("user.home"), ".cargo/bin")
        val cargo = providers.environmentVariable("CARGO").orNull
            ?: cargoHomeBin.resolve("cargo").takeIf(File::canExecute)?.absolutePath
            ?: "cargo"
        val rustc = File(cargo).parentFile?.resolve("rustc")?.takeIf(File::canExecute)?.absolutePath
            ?: cargoHomeBin.resolve("rustc").takeIf(File::canExecute)?.absolutePath
            ?: "rustc"
        val cargoPath = listOf(
            cargoHomeBin.absolutePath,
            "/opt/homebrew/bin",
            "/usr/local/bin",
            providers.environmentVariable("PATH").orNull.orEmpty(),
        ).joinToString(File.pathSeparator)
        val cargoTargetDir = layout.buildDirectory.dir("rust")
        val taskArguments = gradle.startParameter.taskNames
        // Gradle 会把 --rerun 和带参数的测试选项一并保留在任务请求中。
        val requestedTasks = taskArguments.filterIndexed { index, argument ->
            !argument.startsWith("-") && taskArguments.getOrNull(index - 1) !in setOf("--tests", "--device")
        }
        // KSP 会在 JVM 和 Android 构建中读取 Apple 元数据，此时 cinterop 只需生成声明。
        val metadataOnly = requestedTasks.isNotEmpty() && requestedTasks.all { path ->
            val task = path.substringAfterLast(':')
            val module = path.trimStart(':').substringBefore(':')
            module == "app" || module == "desktopApp" ||
                task.contains("jvm", ignoreCase = true) || task.contains("android", ignoreCase = true)
        }

        targets.withType<KotlinNativeTarget>().matching { it.name in rustTargets }.configureEach {
            val rustTarget = rustTargets.getValue(name)
            val appleSdk = appleSdks.getValue(name)
            val archiveDir = cargoTargetDir.map { it.dir("$rustTarget/release") }
            val archive = archiveDir.map { it.file("libpixiv_ech.a") }
            val buildRust = tasks.register<Exec>("buildRust${name.replaceFirstChar { it.uppercaseChar() }}") {
                workingDir(rustDir)
                // AWS-LC 的调试构建体积大且运行慢，两种 Xcode 配置都链接 Release 静态库。
                commandLine(cargo, "build", "--locked", "--release", "--target", rustTarget)
                listOf(
                    "SDKROOT", "SDK_NAME", "SDK_DIR", "PLATFORM_NAME", "EFFECTIVE_PLATFORM_NAME",
                    "PLATFORM_DIR", "TARGET_DEVICE_PLATFORM_NAME", "SUPPORTED_PLATFORMS",
                    "ARCHS", "CURRENT_ARCH", "NATIVE_ARCH", "NATIVE_ARCH_ACTUAL",
                    "MACOSX_DEPLOYMENT_TARGET", "IPHONEOS_DEPLOYMENT_TARGET",
                    "TVOS_DEPLOYMENT_TARGET", "WATCHOS_DEPLOYMENT_TARGET", "XROS_DEPLOYMENT_TARGET",
                    "CFLAGS", "CPPFLAGS", "CXXFLAGS", "LDFLAGS",
                ).forEach { environment.remove(it) }
                environment("PATH", cargoPath)
                environment("IPHONEOS_DEPLOYMENT_TARGET", "18.0")
                environment("CARGO_TARGET_DIR", cargoTargetDir.get().asFile.absolutePath)
                inputs.dir(rustDir.dir("src")).withPathSensitivity(PathSensitivity.RELATIVE)
                inputs.files(listOf("Cargo.toml", "Cargo.lock", "rust-toolchain.toml").map(rustDir::file))
                    .withPathSensitivity(PathSensitivity.RELATIVE)
                inputs.property("rustTarget", rustTarget)
                inputs.property("hostOsArch", System.getProperty("os.arch"))
                inputs.property("iphoneosDeploymentTarget", "18.0")
                inputs.property(
                    "rustcVersion",
                    providers.exec {
                        workingDir(rustDir.asFile)
                        commandLine(rustc, "--version")
                        environment("PATH", cargoPath)
                    }.standardOutput.asText.map(String::trim),
                )
                inputs.property(
                    "appleSdkBuildVersion",
                    providers.exec {
                        commandLine("xcrun", "--sdk", appleSdk, "--show-sdk-build-version")
                        environment.remove("SDKROOT")
                    }.standardOutput.asText.map(String::trim),
                )
                outputs.file(archive)
                // 将静态库纳入 Gradle 构建缓存，源码与工具链未变时直接复用，跳过完整的 Rust/AWS-LC 重编。
                outputs.cacheIf { true }
            }

            val interop = compilations.getByName("main").cinterops.create("pixivEch") {
                definitionFile.set(layout.projectDirectory.file("src/nativeInterop/cinterop/pixivEch.def"))
                includeDirs(rustDir.dir("include"))
                if (!metadataOnly) {
                    extraOpts("-libraryPath", archiveDir.get().asFile.absolutePath, "-staticLibrary", "libpixiv_ech.a")
                }
            }
            tasks.named(interop.interopProcessingTaskName).configure {
                if (!metadataOnly) {
                    dependsOn(buildRust)
                    inputs.file(archive).withPathSensitivity(PathSensitivity.RELATIVE)
                }
                inputs.dir(rustDir.dir("include")).withPathSensitivity(PathSensitivity.RELATIVE)
            }
        }
    }

    sourceSets {
        val androidJvmMain = create("androidJvmMain") {
            dependsOn(commonMain.get())
        }
        androidMain.get().dependsOn(androidJvmMain)
        jvmMain.get().dependsOn(androidJvmMain)
        commonMain.dependencies {
            implementation(project(":common:data"))
            implementation(project(":common:core"))
            implementation(libs.compose.jetbrains.ui.text)

            // Serialization
            implementation(libs.bundles.kotlinx.serialization)
            // Ktor
            implementation(libs.bundles.kotlinx.ktor)
            implementation(project.dependencies.platform(libs.coil3.bom))
            implementation(libs.coil3.network.ktor3)

            // DateTime
            implementation(libs.kotlinx.datetime)
        }

        androidJvmMain.dependencies {
            implementation(project.dependencies.platform(libs.okhttp.bom))
            implementation(libs.okhttp)
            implementation(libs.kotlinx.ktor.client.okhttp)
            // 共享 Java API；Android 运行时使用 AAR 中对应 ABI 的原生库。
            compileOnly(libs.conscrypt.openjdk)
        }

        androidMain.dependencies {
            implementation(libs.conscrypt.android)
        }

        jvmMain.dependencies {
            implementation(libs.conscrypt.openjdk)
        }

        iosMain.dependencies {
            implementation(libs.kotlinx.ktor.client.darwin)
        }

        // 绑定代码只进入 iOS 目标编译；iosMain 元数据也会在非 Mac 主机上编译，那里没有 cinterop 声明。
        iosArm64Main { kotlin.srcDir("src/iosEchNative/kotlin") }
        iosSimulatorArm64Main { kotlin.srcDir("src/iosEchNative/kotlin") }

        iosTest {
            if (liveEch.get() != "1") {
                kotlin.exclude("**/PixivEchLiveTest.kt")
            }
            dependencies { implementation(kotlin("test")) }
        }

        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.okhttp.mockwebserver)
            implementation(libs.okhttp.tls)
            implementation(libs.kotlinx.ktor.client.mock)
        }
    }
}

tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    environment("SIMCTL_CHILD_PIXIV_ECH_LIVE", liveEch.get())
    if (liveEch.get() == "1") {
        // 实网验证复用已启动的模拟器，保留其当前状态。
        standalone.set(false)
        testLogging.showStandardStreams = true
    }
}
