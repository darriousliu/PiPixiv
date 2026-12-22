import com.mrl.pixiv.buildsrc.configureDesktopDbusProguardVerification
import com.mrl.pixiv.buildsrc.configureDesktopProguardBytecodeVerification
import com.mrl.pixiv.buildsrc.configureDesktopSentryMapping
import com.mrl.pixiv.buildsrc.configureDesktopServiceLoaderVerification
import com.mrl.pixiv.buildsrc.generateServiceLoaderProguardRules
import dev.nucleusframework.desktop.application.dsl.TargetFormat
import dev.nucleusframework.desktop.application.tasks.AbstractElectronBuilderPackageTask
import dev.nucleusframework.desktop.application.tasks.AbstractGenerateAotCacheTask
import dev.nucleusframework.desktop.application.tasks.AbstractJPackageTask
import dev.nucleusframework.desktop.application.tasks.AbstractProguardTask

plugins {
    id("pixiv.desktop.compose")
    alias(libs.plugins.composeHotReload)
    alias(libs.plugins.nucleus)
}

val desktopOsName = System.getProperty("os.name").toString()
val desktopOsArch = System.getProperty("os.arch").toString().lowercase()
val desktopLinuxArch = when (desktopOsArch) {
    "amd64", "x86_64" -> "x86_64"
    "aarch64", "arm64" -> "aarch64"
    else -> null
}
// AOT trades additional cache bytes for startup work; keep size-focused builds unchanged.
val desktopAotEnabled = providers.gradleProperty("desktopAot")
    .map(String::toBooleanStrict)
    .getOrElse(false)
val (mmkvNativeLibraryName, mmkvNativeLibraryDependency) = when {
    desktopOsName == "Mac OS X" ->
        "libmmkvc.dylib" to libs.mmkv.kotlin.nativelib.macos

    desktopOsName.startsWith("Windows") ->
        "mmkvc.dll" to libs.mmkv.kotlin.nativelib.windows

    desktopOsName.startsWith("Linux") ->
        "libmmkvc.so" to libs.mmkv.kotlin.nativelib.linux

    else -> error("Unsupported desktop OS: $desktopOsName")
}
val mmkvNativeLibraryEntryPath = if (desktopOsName.startsWith("Linux")) {
    val linuxArch = checkNotNull(desktopLinuxArch) {
        "Unsupported Linux architecture: $desktopOsArch"
    }
    "linux-$linuxArch/$mmkvNativeLibraryName"
} else {
    mmkvNativeLibraryName
}

val (ortNativeEntryPrefix, visionLibraryNames, ortNativeLibraryDependency) = when {
    desktopOsName == "Mac OS X" -> Triple(
        "ai/onnxruntime/native/osx-aarch64",
        listOf("libonnxruntime.dylib", "libonnxruntime4j_jni.dylib"),
        libs.pipixiv.onnxruntime.nativelib.macos.arm64,
    )

    desktopOsName.startsWith("Windows") -> Triple(
        "ai/onnxruntime/native/win-x64",
        listOf("onnxruntime.dll", "onnxruntime4j_jni.dll"),
        libs.pipixiv.onnxruntime.nativelib.windows.x8664,
    )

    desktopOsName.startsWith("Linux") -> Triple(
        "ai/onnxruntime/native/linux-x64",
        listOf("libonnxruntime.so", "libonnxruntime4j_jni.so"),
        libs.pipixiv.onnxruntime.nativelib.linux.x8664,
    )

    else -> error("Unsupported desktop OS: $desktopOsName")
}

val mmkvNativeLibrary = configurations.create("mmkvNativeLibrary") {
    description = "MMKV native library packaged by the desktop launcher"
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
}

val ortNativeLibrary = configurations.create("ortNativeLibrary") {
    description = "ONNX Runtime native libraries packaged by the desktop launcher"
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
}

dependencies {
    add(mmkvNativeLibrary.name, mmkvNativeLibraryDependency)
    add(ortNativeLibrary.name, ortNativeLibraryDependency)
}

val desktopResourcesDirectory = layout.buildDirectory.dir("generated/desktopResources")
val visionPath = "composeResources/files/manga-vision"
val visionResources = desktopResourcesDirectory.map { it.dir(visionPath) }
val ortNoticeFileNames = listOf("onnxruntime-LICENSE", "onnxruntime-ThirdPartyNotices.txt")
val mmkvResourcesDirectory = desktopResourcesDirectory.map { it.dir("composeResources/files/mmkv") }
val packagedMMKVLibraryPath = "composeResources/files/mmkv/$mmkvNativeLibraryName"

val copyOrtNativeLibrariesToDesktopResources =
    tasks.register("copyOrtNativeLibrariesToDesktopResources", Sync::class) {
        group = "build"
        description = "Copies the current platform's ONNX Runtime native libraries and notices into Compose app resources"

        val nativeLibraryArchives = ortNativeLibrary.incoming.files.elements.map { artifacts ->
            artifacts.map { zipTree(it.asFile) }
        }
        from(nativeLibraryArchives) {
            visionLibraryNames.forEach { libName ->
                include("$ortNativeEntryPrefix/$libName")
            }
            eachFile {
                path = "libs/$name"
            }
            includeEmptyDirs = false
        }
        from(nativeLibraryArchives) {
            ortNoticeFileNames.forEach { noticeName ->
                include("META-INF/$noticeName")
            }
            eachFile {
                path = "notices/$name"
            }
            includeEmptyDirs = false
        }
        into(visionResources)

        doLast {
            val expectedFiles = visionLibraryNames.map { "libs/$it" } +
                ortNoticeFileNames.map { "notices/$it" }
            for (relativePath in expectedFiles) {
                val copiedFile = destinationDir.resolve(relativePath)
                check(copiedFile.isFile && copiedFile.length() > 0) {
                    "ONNX Runtime resource $relativePath was not found in ${ortNativeLibrary.files}"
                }
            }
        }
    }

val copyMMKVNativeLibraryToDesktopResources =
    tasks.register("copyMMKVNativeLibraryToDesktopResources", Sync::class) {
        group = "build"
        description = "Copies the current platform's MMKV native library into Compose app resources"

        val nativeLibraryArchives = mmkvNativeLibrary.incoming.files.elements.map { artifacts ->
            artifacts.map { zipTree(it.asFile) }
        }
        from(nativeLibraryArchives) {
            include(mmkvNativeLibraryEntryPath)
            eachFile {
                path = name
            }
            includeEmptyDirs = false
        }
        into(mmkvResourcesDirectory)

        doLast {
            val copiedLibrary = destinationDir.resolve(mmkvNativeLibraryName)
            check(copiedLibrary.isFile) {
                "MMKV native library $mmkvNativeLibraryEntryPath was not found in ${mmkvNativeLibrary.files}"
            }
        }
    }

// 桌面打包防线：校验随包原生资源目录不含 macOS dSYM 符号包及跨 OS 冗余原生库。
val verifyDesktopNativeBundle = tasks.register("verifyDesktopNativeBundle") {
    group = "verification"
    description = "Verifies desktop packaged resources contain no dSYM bundles or foreign-OS native libraries"
    dependsOn(copyMMKVNativeLibraryToDesktopResources, copyOrtNativeLibrariesToDesktopResources)
    val resourcesDirProvider = desktopResourcesDirectory
    val currentOs = desktopOsName
    val expectedFiles = visionLibraryNames.map { "$visionPath/libs/$it" } +
        ortNoticeFileNames.map { "$visionPath/notices/$it" }
    doLast {
        val root = resourcesDirProvider.get().asFile
        for (entry in expectedFiles) {
            val file = root.resolve(entry)
            check(file.isFile && file.length() > 0) { "缺少漫画识别运行库或许可文件：$file" }
        }
        val forbiddenExtensions = when {
            currentOs == "Mac OS X" -> setOf("so", "dll")
            currentOs.startsWith("Windows") -> setOf("so", "dylib")
            currentOs.startsWith("Linux") -> setOf("dylib", "dll")
            else -> emptySet()
        }
        val violations = mutableListOf<String>()
        root.walkTopDown().forEach { entry ->
            if (entry.name.endsWith(".dSYM", ignoreCase = true) ||
                entry.absolutePath.contains(".dSYM/", ignoreCase = true)
            ) {
                violations += "dSYM artifact found: ${entry.relativeTo(root)}"
            }
            if (entry.isFile && entry.extension.lowercase() in forbiddenExtensions) {
                violations += "Foreign-OS native library found for $currentOs: ${entry.relativeTo(root)}"
            }
        }
        check(violations.isEmpty()) {
            "Desktop native bundle verification failed:\n${violations.joinToString("\n")}"
        }
    }
}

tasks.named("check") {
    dependsOn(verifyDesktopNativeBundle)
}

dependencies {
    implementation(project(":composeApp"))
    implementation(project(":common:core"))
    implementation(project(":common:data"))
    implementation(project(":common:network"))
    implementation(project(":common:repository"))
    implementation(project(":common:ui"))
    implementation(project(":lib_strings"))
    implementation(libs.bundles.compose.baselibs)
    implementation(libs.compose.jetbrains.compose.resources)
    implementation(libs.nucleus.application)
    implementation(libs.nucleus.window.runtime)
    implementation(libs.koin.compose)
    implementation(platform(libs.kotlinx.coroutines.bom))
    implementation(libs.kotlinx.coroutines.core)
    implementation(platform(libs.coil3.bom))
    implementation(libs.bundles.coil3)
    implementation(libs.zoomimage.core)
    implementation(libs.kotlinx.ktor.client.core)
    implementation(libs.filekit.core)
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(project(":feature:image-preview"))
    testImplementation(libs.bundles.compose.navigation3)
}

nucleus {
    application {
        mainClass = "com.mrl.pixiv.MainKt"

        nativeDistributions {
            includeAllModules = true
            cleanupNativeLibs = true
            enableAotCache = desktopAotEnabled
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.AppImage, TargetFormat.Deb)
            packageName = rootProject.name
            packageVersion = findProperty("versionName")?.toString()
            description = "An open-source third-party Pixiv client built with Compose Multiplatform"
            homepage = "https://github.com/darriousliu/PiPixiv"
            windows {
                iconFile.set(file("icons/pipixiv.ico"))
                shortcut = true
                msi {
                    perMachine = false
                    oneClick = false
                }
                msiPackageVersion = findProperty("versionName")?.toString()
                upgradeUuid = "650ae9c7-32ad-400e-93f3-6b0874eccc1c"
                menuGroup = rootProject.name
            }
            linux {
                iconFile.set(file("icons/pipixiv.png"))
                shortcut = true
                appCategory = "Graphics"
                // electron-builder 打 deb 时必须有维护者，否则直接失败。
                debMaintainer = "Darrious Liu <60057825+master-lzh@users.noreply.github.com>"
                // 覆盖 electron-builder 为 Electron 预设的依赖：Tao 窗口需要 GTK3，
                // 登录页 WebView 需要 WebKitGTK 4.1，AWT 需要 libXtst。
                debDepends = listOf("libgtk-3-0", "libwebkit2gtk-4.1-0", "libxtst6")
            }
            macOS {
                iconFile.set(file("icons/pipixiv.icns"))
                bundleID = "com.mrl.pixiv"
                // The bundled MMKV native library targets macOS 12.0.
                minimumSystemVersion = "12.0"
            }
        }

        buildTypes.release.proguard {
            version.set("7.10.0")
        }

        jvmArgs("--enable-native-access", "ALL-UNNAMED", "-Djava.net.useSystemProxies=true")
        if (desktopOsName == "Mac OS X") {
            jvmArgs("-XstartOnFirstThread")
        }
    }
}

tasks.withType<AbstractGenerateAotCacheTask>().configureEach {
    safetyTimeoutSeconds.set(90)
    doFirst {
        // Nucleus 2.5.14 only checks that a cache exists after training.
        // Never let an older cache hide a failed training process.
        distributableDir.get().asFile.walkTopDown()
            .filter { it.isFile && it.name == "app.aot" }
            .forEach { cache -> check(cache.delete()) { "Cannot remove stale AOT cache: $cache" } }
    }
}

if (desktopAotEnabled && findProperty("debug") != "true") {
    val verifyReleaseAotCache = tasks.register<Exec>("verifyReleaseAotCache") {
        group = "verification"
        description = "Requires the packaged JVM to load its freshly trained AOT cache"
        dependsOn("generateReleaseAotCache")
        // The training branch exits before opening a window or initializing user data/analytics.
        environment("JAVA_TOOL_OPTIONS", "-XX:AOTMode=on -Dnucleus.aot.mode=training -Xlog:aot=info")
        doFirst {
            val distribution = tasks.named<AbstractGenerateAotCacheTask>("generateReleaseAotCache")
                .get().distributableDir.get().asFile
            val appName = rootProject.name
            val launcher = when {
                desktopOsName == "Mac OS X" -> distribution.resolve("$appName.app/Contents/MacOS/$appName")
                desktopOsName.startsWith("Windows") -> distribution.resolve("$appName/$appName.exe")
                else -> distribution.resolve("$appName/bin/$appName")
            }
            check(launcher.isFile) { "Packaged launcher not found: $launcher" }
            commandLine(launcher.absolutePath)
        }
    }
    val aotPackageTasks = setOf(
        "packageReleaseDmg",
        "packageReleaseMsi",
        "packageReleaseAppImage",
        "packageReleaseDeb",
    )
    tasks.matching { it.name in aotPackageTasks }.configureEach {
        dependsOn(verifyReleaseAotCache)
    }
}

val prepareDesktopAppResources = tasks.withType<Sync>().matching { it.name == "prepareAppResources" }
prepareDesktopAppResources.configureEach {
    dependsOn(verifyDesktopNativeBundle)
    // Include a real file in the installer; loading MMKV must never extract resources at startup.
    from(desktopResourcesDirectory) {
        include(packagedMMKVLibraryPath, "$visionPath/**")
    }
}

val verifyMMKVNativeLibraryPackaging = tasks.register("verifyMMKVNativeLibraryPackaging") {
    group = "verification"
    description = "Checks that MMKV is available as a native distribution resource"
    dependsOn(prepareDesktopAppResources)

    val libraryFile = providers.provider {
        prepareDesktopAppResources.single().destinationDir.resolve(packagedMMKVLibraryPath)
    }
    inputs.file(libraryFile)

    doLast {
        val library = libraryFile.get()
        check(library.isFile && library.length() > 0) {
            "MMKV native library is missing from the desktop distribution resources: $library"
        }
    }
}

tasks.withType<AbstractJPackageTask>().configureEach {
    dependsOn(verifyMMKVNativeLibraryPackaging)
}

tasks.withType<AbstractElectronBuilderPackageTask>().configureEach {
    doFirst {
        // Nucleus 会复用已有的元数据，打包前重新生成以确保安装包使用当前版本。
        val packageMetadata = destinationDir.file("package.json").get().asFile
        check(!packageMetadata.exists() || packageMetadata.delete()) {
            "无法清理旧的桌面安装包元数据：$packageMetadata"
        }
    }
}

if (desktopOsName.startsWith("Linux")) {
    val appImageMetadataDir = layout.projectDirectory.dir("linux")
    afterEvaluate {
        listOf(
            Triple("createDistributable", "prepareAppImageDistributable", "packageAppImage"),
            Triple("createReleaseDistributable", "prepareReleaseAppImageDistributable", "packageReleaseAppImage"),
        ).forEach { (distributableTaskName, stagingTaskName, packageTaskName) ->
            if (tasks.names.contains(packageTaskName) && tasks.names.contains(distributableTaskName)) {
                val distributableTask = tasks.named<AbstractJPackageTask>(distributableTaskName)
                val stagingDir = layout.buildDirectory.dir("compose/binaries/$stagingTaskName")
                val stagingTask = tasks.register<Sync>(stagingTaskName) {
                    group = "build"
                    description = "Stages AppStream metadata into the Linux AppImage distributable"
                    dependsOn(distributableTask)
                    if (desktopAotEnabled && packageTaskName == "packageReleaseAppImage" && findProperty("debug") != "true") {
                        dependsOn("verifyReleaseAotCache")
                    }
                    from(distributableTask.flatMap { it.destinationDir })
                    // 仅向 AppImage 注入 AppStream 元数据与对应 desktop 文件，供 appstreamcli validate-tree 校验。
                    from(appImageMetadataDir.file("com.mrl.pixiv.appdata.xml")) {
                        into("${rootProject.name}/usr/share/metainfo")
                    }
                    from(appImageMetadataDir.file("PiPixiv.desktop")) {
                        into("${rootProject.name}/usr/share/applications")
                    }
                    into(stagingDir)
                }
                tasks.named<AbstractElectronBuilderPackageTask>(packageTaskName).configure {
                    dependsOn(stagingTask)
                    appImageRoot.set(stagingDir)
                }
            }
        }
    }
}

val directJvmRunTasks = setOf("run", "hotRun", "hotDev")
tasks.withType(JavaExec::class.java).configureEach {
    if (name in directJvmRunTasks) {
        systemProperty("java.net.useSystemProxies", "true")
        dependsOn(copyMMKVNativeLibraryToDesktopResources, copyOrtNativeLibrariesToDesktopResources)
        systemProperty(
            "compose.application.resources.dir",
            desktopResourcesDirectory.get().asFile.absolutePath,
        )
    }
}

tasks.matching { it.name == "hotRunAsync" || it.name == "hotDevAsync" }.configureEach {
    dependsOn(copyMMKVNativeLibraryToDesktopResources, copyOrtNativeLibrariesToDesktopResources)
}

logger.quiet("debug: ${findProperty("debug")}")

if (findProperty("debug") != "true") {
    afterEvaluate {
        val proguardReleaseJars = tasks.named<AbstractProguardTask>("proguardReleaseJars")
        proguardReleaseJars.configure {
            doFirst {
                layout.buildDirectory.file("compose/binaries/main-release/proguard")
                    .get().asFile.mkdirs()
            }
        }
        val proguardOutputJar = proguardReleaseJars.flatMap { task ->
            task.destinationDir.file(task.mainJarBaseName)
        }
        configureDesktopProguardBytecodeVerification(
            proguardTask = proguardReleaseJars,
            outputJar = proguardOutputJar,
        )
        configureDesktopServiceLoaderVerification(
            proguardTask = proguardReleaseJars,
            outputJar = proguardOutputJar,
            requiredServices = if (desktopOsName.startsWith("Linux")) {
                setOf("org.freedesktop.dbus.spi.transport.ITransportProvider")
            } else {
                emptySet()
            },
        )
        if (desktopOsName.startsWith("Linux")) {
            configureDesktopDbusProguardVerification(
                proguardTask = proguardReleaseJars,
                outputJar = proguardOutputJar,
            )
        }
        configureDesktopSentryMapping(
            proguardTask = proguardReleaseJars,
            mappingFile = layout.buildDirectory.file("compose/binaries/main-release/proguard/mapping.txt"),
            outputJar = proguardOutputJar,
            organization = "pipixiv",
            sentryProject = "pipixiv",
        )
    }

    tasks.withType(AbstractProguardTask::class.java) {
        val proguardFile = File.createTempFile("tmp", ".pro", temporaryDir)
        proguardFile.deleteOnExit()

        nucleus.application.buildTypes.release.proguard {
            configurationFiles.from(proguardFile, file("compose-desktop.pro"))
            optimize.set(false) // fixme(tarsin): proguard internal error
            // Sentry restores these names using the mapping UUID embedded before packaging.
            obfuscate.set(true)
            joinOutputJars.set(true)
        }

        doFirst {
            val runtimeJars = sourceSets["main"].runtimeClasspath
                .filter { it.extension == "jar" }
            proguardFile.bufferedWriter().use { proguardFileWriter ->
                runtimeJars.forEach { jar ->
                    val zip = zipTree(jar)
                    zip.matching { include("META-INF/**/proguard/*.pro") }.forEach {
                        proguardFileWriter.appendLine("########   ${jar.name} ${it.name}")
                        proguardFileWriter.appendLine(it.readText())
                    }
                }
                val serviceRules = generateServiceLoaderProguardRules(runtimeJars)
                if (serviceRules.isNotEmpty()) {
                    proguardFileWriter.appendLine("########   META-INF/services")
                    proguardFileWriter.appendLine(serviceRules)
                }
            }
        }
    }
} else {
    nucleus.application.buildTypes.release.proguard {
        isEnabled.set(false)
    }
}
