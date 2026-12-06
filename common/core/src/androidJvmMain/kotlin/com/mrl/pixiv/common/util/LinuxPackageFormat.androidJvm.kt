package com.mrl.pixiv.common.util

actual val linuxPackageFormat: LinuxPackageFormat? by lazy {
    when {
        platform != Platform.Desktop.Linux -> null
        // AppImage 运行时会把 APPIMAGE 设为镜像文件路径；Linux 上另一种发布格式只有 deb。
        System.getenv("APPIMAGE") != null -> LinuxPackageFormat.AppImage
        else -> LinuxPackageFormat.Deb
    }
}
