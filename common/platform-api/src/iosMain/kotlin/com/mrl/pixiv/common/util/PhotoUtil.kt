package com.mrl.pixiv.common.util

import platform.Foundation.NSURL

interface PhotoUtil {
    /** 请求或检查相册写入权限，返回是否允许保存图片到相册。 */
    suspend fun requestAlbumPermission(): Boolean = true

    suspend fun saveToAlbum(fileUri: NSURL, callback: suspend (String?) -> Unit)
}
