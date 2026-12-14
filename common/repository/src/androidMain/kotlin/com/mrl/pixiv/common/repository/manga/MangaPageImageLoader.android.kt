package com.mrl.pixiv.common.repository.manga

import android.provider.MediaStore
import androidx.core.net.toUri
import com.mrl.pixiv.common.util.AppUtil
import java.io.IOException

internal actual suspend fun readDownloadedMangaUri(fileUri: String): ByteArray? {
    val uri = fileUri.toUri()
    if (uri.scheme != "content" || uri.authority != MediaStore.AUTHORITY) return null
    return try {
        AppUtil.appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
