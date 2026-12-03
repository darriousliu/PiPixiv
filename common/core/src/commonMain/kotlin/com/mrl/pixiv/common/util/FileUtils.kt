package com.mrl.pixiv.common.util

import net.sergeych.sprintf.format

private const val KB = 1024
private const val MB = KB * 1024
private const val GB = MB * 1024

fun Long.adaptiveFileSize1(): String {
    return when (this) {
        in 0L..<KB -> "%.2f B".format(toFloat())
        in KB..<MB -> "%.2f KB".format(toFloat() / KB)
        in MB..<GB -> "%.2f MB".format(toFloat() / MB)
        else -> "%.2f GB".format(toFloat() / GB)
    }
}
