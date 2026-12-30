package com.mrl.pixiv.common.util

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogParent
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileSaveUtilTest {

    @Test
    fun linuxFallsBackToUnparentedDialogWhenExportHandleUnavailableAndPortalIsAvailable() = runBlocking {
        val expected = PlatformFile(File("/tmp/pipixiv-saved.png"))
        var receivedSettings: FileKitDialogSettings? = null
        var probeCount = 0

        val result = selectDesktopSaveFile(
            desktopPlatform = Platform.Desktop.Linux,
            suggestedName = "illust_123",
            defaultExtension = "png",
            windowsHandle = { error("Linux 不应读取 Windows 句柄") },
            acquireLinuxPortalParent = { null },
            isLinuxXdgPortalAvailable = {
                probeCount++
                true
            },
            openFileSaver = { _, _, settings ->
                receivedSettings = settings
                expected
            },
        )

        assertEquals(expected, result)
        assertEquals(1, probeCount)
        assertNull(receivedSettings?.parent, "合成器不支持 xdg_foreign 但 XDG Portal 可用时应允许无父窗口打开")
    }

    @Test
    fun linuxBlocksAwtFallbackWhenExportHandleAndPortalAreBothUnavailable() = runBlocking {
        val saverCalled = AtomicBoolean(false)

        val error = assertFailsWith<IllegalStateException> {
            selectDesktopSaveFile(
                desktopPlatform = Platform.Desktop.Linux,
                suggestedName = "illust_123",
                defaultExtension = "png",
                windowsHandle = { error("Linux 不应读取 Windows 句柄") },
                acquireLinuxPortalParent = { null },
                isLinuxXdgPortalAvailable = { false },
                openFileSaver = { _, _, _ ->
                    saverCalled.set(true)
                    null
                },
            )
        }

        assertFalse(saverCalled.get(), "XDG Portal 不可用时不得调用 openFileSaver 触发 AWT 回退")
        assertTrue(error.message.orEmpty().contains("unavailable"))
    }

    @Test
    fun linuxPreservesNativeParentsAndReleasesWaylandExportOnFailure() = runBlocking {
        var x11Settings: FileKitDialogSettings? = null
        selectDesktopSaveFile(
            desktopPlatform = Platform.Desktop.Linux,
            suggestedName = "illust_x11",
            defaultExtension = "jpg",
            windowsHandle = { error("Linux 不应读取 Windows 句柄") },
            acquireLinuxPortalParent = { LinuxDialogParentHandle.X11(0x1234L) },
            isLinuxXdgPortalAvailable = { error("已有原生父窗口句柄时无需探测 Portal") },
            openFileSaver = { _, _, settings ->
                x11Settings = settings
                null
            },
        )
        assertEquals(FileKitDialogParent.x11(0x1234L), x11Settings?.parent)

        val closeCount = AtomicInteger(0)
        var waylandSettings: FileKitDialogSettings? = null
        assertFailsWith<RuntimeException> {
            selectDesktopSaveFile(
                desktopPlatform = Platform.Desktop.Linux,
                suggestedName = "illust_wl",
                defaultExtension = "png",
                windowsHandle = { error("Linux 不应读取 Windows 句柄") },
                acquireLinuxPortalParent = {
                    LinuxDialogParentHandle.Wayland("exported-handle-1") {
                        closeCount.incrementAndGet()
                    }
                },
                isLinuxXdgPortalAvailable = { error("已有原生父窗口句柄时无需探测 Portal") },
                openFileSaver = { _, _, settings ->
                    waylandSettings = settings
                    throw RuntimeException("模拟对话框异常")
                },
            )
        }
        assertEquals(FileKitDialogParent.wayland("exported-handle-1"), waylandSettings?.parent)
        assertEquals(1, closeCount.get(), "Wayland 导出句柄必须在 finally 中释放")
    }
}
