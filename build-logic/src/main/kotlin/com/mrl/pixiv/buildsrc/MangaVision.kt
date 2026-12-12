package com.mrl.pixiv.buildsrc

import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitivity
import org.gradle.kotlin.dsl.register

/** 不同变体共用源码、Python 环境和同架构的原生构建目录。 */
abstract class MangaVisionBuildLock : BuildService<BuildServiceParameters.None>

abstract class BuildMangaVision : Exec() {
    @get:OutputDirectory
    abstract val libraries: DirectoryProperty

    @get:OutputDirectory
    abstract val notices: DirectoryProperty
}

/** 应用只打包当前平台的运行库和 JNI 桥。本地默认从源码构建，CI 复用锁定的 SDK。 */
fun Project.registerMangaVisionBuild(
    name: String = "buildMangaVision",
    androidSdk: Provider<Directory>? = null,
    androidNdk: Provider<Directory>? = null,
) = tasks.register<BuildMangaVision>(name) {
    group = "build"
    usesService(gradle.sharedServices.registerIfAbsent("mangaVisionBuild", MangaVisionBuildLock::class.java) {
        maxParallelUsages.set(1)
    })
    val source = rootProject.layout.projectDirectory.dir("native/manga-vision")
    val cache = rootProject.layout.buildDirectory.dir("manga-vision")
    val windows = System.getProperty("os.name").startsWith("Windows")
    val target = if (androidSdk == null) "desktop" else "android"
    val python = providers.gradleProperty("mangaVisionPython").orElse(if (windows) "python" else "python3")
    val prebuilt = providers.gradleProperty("mangaVisionPrebuilt").map(String::toBooleanStrict).orElse(false)
    inputs.files(source.asFileTree.matching {
        include("build.py", "CMakeLists.txt", "vision.cpp", "visual.config", "runtime-lock.json", "requirements.txt")
    }).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.property("prebuilt", prebuilt)
    inputs.property("target", target)
    inputs.property("host", System.getProperty("os.name") + "-" + System.getProperty("os.arch"))
    inputs.property("python", python)
    if (androidNdk != null) inputs.file(androidNdk.map { it.file("source.properties") })

    doFirst {
        commandLine(
            python.get(), source.file("build.py").asFile, target,
            "--libs", libraries.get().asFile, "--notices", notices.get().asFile,
            "--cache", cache.get().asFile,
        )
        if (prebuilt.get()) args("--prebuilt")
        if (androidSdk != null && androidNdk != null) {
            args("--sdk", androidSdk.get().asFile, "--ndk", androidNdk.get().asFile)
        }
    }
}
