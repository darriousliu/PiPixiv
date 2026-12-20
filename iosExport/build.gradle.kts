import org.jetbrains.kotlin.gradle.plugin.mpp.StaticLibrary
import org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.composeMultiplatform)
}

val platformApiDependency = dependencies.project(":common:platform-api")
val fastIpa = providers.environmentVariable("PIPIXIV_FAST_IPA").orNull == "YES"

kotlin {
    jvmToolchain(25)

    iosArm64 {
        // 仅开发 IPA 采用 Kotlin/Native 的非优化链接与依赖缓存。Xcode 仍按 Release 打包，
        // 保留正常的日志级别并禁用 HotSwan。两个开关均为 KotlinNativeLink 的缓存输入。
        if (fastIpa) {
            binaries.withType<StaticLibrary>().configureEach {
                optimized = false
                debuggable = true
            }
        }
    }
    iosSimulatorArm64()

    // Kotlin 2.5 起使用 export { swift { } }；直接声明的 api 依赖会自动导出，无需再逐个 export()
    export {
        @OptIn(ExperimentalSwiftExportDsl::class)
        swift {
            moduleName = "PiPixivKit"
            rootPackage = "com.mrl.pixiv.ios"

            // 注册 Xcode 构建阶段调用的 embedSwiftExportForXcode 任务
            xcodeIntegration {
                configure(platformApiDependency) {
                    moduleName = "PiPixivPlatform"
                    rootPackage = "com.mrl.pixiv.common"
                }
            }
        }
    }

    sourceSets {
        iosMain.dependencies {
            implementation(project(":composeApp"))
            api(project(":common:platform-api"))
        }
    }
}

// Android Studio 注入的 Build Analyzer 会在任务图就绪时读取所有任务的输出，而 KGP 2.5.0 的
// copy*SPMIntermediates 计算输出时要先读 SwiftExport/<target>/modules.json。clean 之后这个文件
// 还没生成，Studio 里的 iOS 构建会直接失败。这里让“只拷贝本模块接口”的过滤等 modules.json
// 生成后再生效：任务执行时它总是已经存在，拷贝结果不变。
// 这些任务在本脚本的 afterEvaluate 之后才注册，所以放在 projectsEvaluated（仍早于任务图就绪）。
val exportTasks = tasks
val syntheticPackagesDir = rootProject.layout.buildDirectory.dir("kotlin/swiftSyntheticPackages")

// Tencent/MMKV 2.5.0 的 Package.swift 仅声明了 z/c++ 链接项而遗漏 UIKit；
// Kotlin 2.5 Swift Export 会把上游 SwiftPM 依赖打成独立动态库 KotlinMultiplatformLinkedPackageDylib，
// 导致链接 MMKV.o 时缺少 UIApplication 等 UIKit 符号。此处幂等补齐 iOS 平台的 UIKit 链接声明。
fun patchSyntheticDylibUiKitLinkerSetting(baseDir: File) {
    if (!baseDir.isDirectory) return
    baseDir.listFiles()?.forEach { bucketDir ->
        val manifest = bucketDir.resolve("subpackages/KotlinMultiplatformLinkedPackageDylib/Package.swift")
        if (!manifest.isFile) return@forEach
        val original = manifest.readText()
        if ("linkedFramework(\"UIKit\"" in original) return@forEach
        val targetBlockSuffix = "\n      ]\n    )\n  ]\n)"
        if (targetBlockSuffix !in original) return@forEach
        val patched = original.replace(
            targetBlockSuffix,
            "\n      ],\n      linkerSettings: [\n        .linkedFramework(\"UIKit\", .when(platforms: [.iOS]))\n      ]\n    )\n  ]\n)",
        )
        val wasReadOnly = !manifest.canWrite()
        if (wasReadOnly) manifest.setWritable(true)
        try {
            manifest.writeText(patched)
        } finally {
            if (wasReadOnly) manifest.setReadOnly()
        }
    }
}

gradle.projectsEvaluated {
    exportTasks.names.filter { it.startsWith("copy") && it.endsWith("SPMIntermediates") }.forEach { taskName ->
        exportTasks.named(taskName).configure {
            @Suppress("UNCHECKED_CAST")
            val filterToOwnModules = property("filterInterfacesToOwnModules") as Property<Boolean>
            val swiftModulesFile = property("swiftModulesFile") as RegularFileProperty
            if (filterToOwnModules.getOrElse(false)) {
                filterToOwnModules.set(swiftModulesFile.locationOnly.map { it.asFile.exists() })
            }
        }
    }
    exportTasks.names
        .filter { it == "generateSyntheticLinkageSwiftPMImportProjectForCinteropsAndLdDump" }
        .forEach { taskName ->
            exportTasks.named(taskName).configure {
                doLast {
                    patchSyntheticDylibUiKitLinkerSetting(syntheticPackagesDir.get().asFile)
                }
            }
        }
    exportTasks.names
        .filter { it.endsWith("BuildSPMPackage") }
        .forEach { taskName ->
            exportTasks.named(taskName).configure {
                doFirst {
                    patchSyntheticDylibUiKitLinkerSetting(syntheticPackagesDir.get().asFile)
                }
            }
        }
}
