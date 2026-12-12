package com.mrl.pixiv.common.repository.manga

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHAsset
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHImageManager
import platform.Photos.PHImageRequestOptions
import platform.Photos.PHImageRequestOptionsVersionOriginal
import platform.Photos.PHPhotoLibrary
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun readDownloadedMangaUri(fileUri: String): ByteArray? {
    if (!fileUri.startsWith("ph://")) return null
    val status = PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite)
    if (status != PHAuthorizationStatusAuthorized && status != PHAuthorizationStatusLimited) return null

    val assets = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(fileUri.removePrefix("ph://")), null)
    val asset = assets.firstObject as? PHAsset ?: return null
    val options = PHImageRequestOptions().apply {
        networkAccessAllowed = false
        version = PHImageRequestOptionsVersionOriginal
    }
    val manager = PHImageManager.defaultManager()
    return suspendCancellableCoroutine { continuation ->
        val requestId = manager.requestImageDataAndOrientationForAsset(asset, options) { data, _, _, _ ->
            if (continuation.isActive) {
                continuation.resume(data?.bytes?.readBytes(data.length.toInt()))
            }
        }
        continuation.invokeOnCancellation { manager.cancelImageRequest(requestId) }
    }
}
