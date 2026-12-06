package com.mrl.pixiv.common.util

/** Linux 桌面版发布的安装包格式，应用内更新据此下载同一种格式。 */
enum class LinuxPackageFormat(val extension: String) {
    AppImage(".AppImage"),
    Deb(".deb"),
}

/** 当前进程来自哪种 Linux 安装包；非 Linux 平台为 null。 */
expect val linuxPackageFormat: LinuxPackageFormat?
