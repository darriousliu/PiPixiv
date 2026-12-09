package com.mrl.pixiv.di

import com.ctrip.flight.mmkv.MMKVCLibLoader
import com.ctrip.flight.mmkv.MMKVLogLevel
import com.ctrip.flight.mmkv.initialize
import com.mrl.pixiv.common.analytics.logException
import com.mrl.pixiv.common.logs.AppLogStore
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.filesDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

actual fun initializeMMKV(logLevel: MMKVLogLevel) {
    try {
        initialize(
            rootDir = (FileKit.filesDir / "mmkv").absolutePath(),
            loader = MMKVCLibLoader(::resolveMMKVNativeLibrary),
            logLevel = logLevel,
        )
    } catch (e: Throwable) {
        if (e is VirtualMachineError) throw e
        // 启动阶段原生库加载失败时同步输出到 stderr，避免终端和 CI 中无日志静默退出。
        System.err.println("Desktop MMKV storage initialization failed: ${e.message ?: e::class.simpleName}")
        e.printStackTrace(System.err)
        runCatching {
            AppLogStore.recordCrash(e, "MMKV", "Desktop storage initialization failed")
        }
        logException(e)
        exitProcess(-1)
    }
}

private fun resolveMMKVNativeLibrary(): String {
    val resourcesDirectory = requireNotNull(
        System.getProperty("compose.application.resources.dir"),
    ) {
        "Compose application resources directory is unavailable. " +
            "Run the desktop app through a Gradle run or packaging task."
    }
    val libraryName = when (val osName = System.getProperty("os.name")) {
        "Mac OS X" -> "libmmkvc.dylib"
        else -> when {
            osName.startsWith("Windows") -> "mmkvc.dll"
            osName.startsWith("Linux") -> "libmmkvc.so"
            else -> error("Unsupported desktop OS: $osName")
        }
    }
    // Gradle includes this file in the installer. Startup only resolves the installed file.
    val libraryPath = Path.of(resourcesDirectory, "composeResources", "files", "mmkv", libraryName)
        .toAbsolutePath()
        .normalize()
    check(Files.isRegularFile(libraryPath)) {
        "MMKV native library is missing: $libraryName"
    }
    return libraryPath.toRealPath().toString()
}
