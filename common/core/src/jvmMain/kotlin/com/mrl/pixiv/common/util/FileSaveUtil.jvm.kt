package com.mrl.pixiv.common.util

import dev.nucleusframework.window.tao.XdgPortalParent
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogParent
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.openFileSaver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.Properties

private const val XDG_PORTAL_BUS_NAME = "org.freedesktop.portal.Desktop"
private const val XDG_PORTAL_OBJECT_PATH = "/org/freedesktop/portal/desktop"
private const val XDG_FILE_CHOOSER_INTERFACE = "org.freedesktop.portal.FileChooser"

internal actual suspend fun platformSelectSaveFile(
    suggestedName: String,
    defaultExtension: String?,
): PlatformFile? {
    val window = desktopWindowServices().window
    return selectDesktopSaveFile(
        desktopPlatform = platform,
        suggestedName = suggestedName,
        defaultExtension = defaultExtension,
        windowsHandle = { window.nativeHandle },
        acquireLinuxPortalParent = {
            when (val resolved = window.xdgPortalParent()) {
                is XdgPortalParent.X11 -> LinuxDialogParentHandle.X11(resolved.xid)
                is XdgPortalParent.Wayland -> LinuxDialogParentHandle.Wayland(resolved.handle, resolved::close)
                null -> null
            }
        },
        isLinuxXdgPortalAvailable = ::isXdgFileChooserPortalAvailable,
        openFileSaver = { name, ext, dialogSettings ->
            FileKit.openFileSaver(
                suggestedName = name,
                defaultExtension = ext,
                dialogSettings = dialogSettings,
            )
        },
    )
}

internal sealed interface LinuxDialogParentHandle {
    data class X11(val xid: Long) : LinuxDialogParentHandle

    class Wayland(
        val handle: String,
        private val onClose: () -> Unit,
    ) : LinuxDialogParentHandle, AutoCloseable {
        override fun close() = onClose()
    }
}

/**
 * 桌面端保存文件对话框调度入口。
 *
 * 在 Linux 上优先借用原生 X11 / Wayland 父窗口句柄；若当前合成器不支持 `xdg_foreign` 导出，
 * 则通过会话 D-Bus 核验 `org.freedesktop.portal.FileChooser` 可用性：可用时按 XDG Portal 规范
 * 以无父窗口（`parent = null`，即空 `parent_window`）打开原生对话框，避免误报失败；
 * 不可用时直接报错，防止 FileKit 回退到 AWT 文件对话框并在 Tao 进程内拉起第二套窗口系统（PIPIXIV-4Q）。
 */
internal suspend fun selectDesktopSaveFile(
    desktopPlatform: Platform,
    suggestedName: String,
    defaultExtension: String?,
    windowsHandle: () -> Long,
    acquireLinuxPortalParent: () -> LinuxDialogParentHandle?,
    isLinuxXdgPortalAvailable: () -> Boolean,
    openFileSaver: suspend (
        suggestedName: String,
        defaultExtension: String?,
        dialogSettings: FileKitDialogSettings,
    ) -> PlatformFile?,
): PlatformFile? {
    var portalParent: LinuxDialogParentHandle? = null
    try {
        val parent = when (desktopPlatform) {
            Platform.Desktop.Windows -> FileKitDialogParent.windows(windowsHandle())
            Platform.Desktop.Linux -> {
                // 在切回调用方调度器之前完成赋值，避免协程取消时丢失已导出的 Wayland 句柄而无法在 finally 中释放。
                withContext(Dispatchers.IO) { portalParent = acquireLinuxPortalParent() }
                when (val resolved = portalParent) {
                    is LinuxDialogParentHandle.X11 -> FileKitDialogParent.x11(resolved.xid)
                    is LinuxDialogParentHandle.Wayland -> FileKitDialogParent.wayland(resolved.handle)
                    null -> {
                        val portalAvailable = withContext(Dispatchers.IO) {
                            isLinuxXdgPortalAvailable()
                        }
                        check(portalAvailable) {
                            "The XDG desktop portal file chooser is unavailable."
                        }
                        null
                    }
                }
            }
            // FileKit 0.15+ 在 macOS 上直接打开原生 NS(Save/Open)Panel，暂不接受借用的 NSWindow 父窗口；严禁构造 AWT 父窗口。
            else -> null
        }
        return openFileSaver(
            suggestedName,
            defaultExtension,
            FileKitDialogSettings(parent = parent),
        )
    } finally {
        (portalParent as? LinuxDialogParentHandle.Wayland)?.close()
    }
}

/**
 * 与 FileKit 的 `DbusXdgFileChooserTransport.isAvailable()` 使用一致的会话总线探针，
 * 确认桌面环境存在可用的 XDG FileChooser Portal 服务。
 */
internal fun isXdgFileChooserPortalAvailable(): Boolean = try {
    DBusConnectionBuilder.forSessionBus().build().use { connection ->
        val properties = connection.getRemoteObject(
            XDG_PORTAL_BUS_NAME,
            XDG_PORTAL_OBJECT_PATH,
            Properties::class.java,
        )
        properties.Get<Any>(XDG_FILE_CHOOSER_INTERFACE, "version")
        true
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}
