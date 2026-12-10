package com.mrl.pixiv.common.repository

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.network.ImageClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.strings.download_failed
import com.mrl.pixiv.strings.download_success
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.write
import io.ktor.client.HttpClient
import io.ktor.client.request.request
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.asSource
import kotlinx.coroutines.CancellationException
import kotlinx.io.buffered
import kotlinx.io.readByteArray
import org.koin.core.annotation.Single
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named

/** 下载并保存小说正文内嵌上传插图到用户选定文件。 */
@Single
class NovelImageSaveService : KoinComponent {
    private val imageHttpClient: RoutedHttpClient<HttpClient> by inject(named<ImageClient>())

    suspend fun saveImageToFile(imageUrl: String, file: PlatformFile): Boolean {
        return try {
            imageHttpClient.withClient { client ->
                val response = client.request {
                    url(imageUrl)
                }
                if (response.status.isSuccess()) {
                    val bytes = response.bodyAsChannel().asSource().buffered().use { it.readByteArray() }
                    file.write(bytes)
                    ToastUtil.safeShortToast(RStrings.download_success)
                    true
                } else {
                    ToastUtil.safeShortToast(RStrings.download_failed)
                    false
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Logger.e(throwable = error, tag = "NovelImageSaveService") { "Unable to save embedded novel image" }
            ToastUtil.safeShortToast(RStrings.download_failed)
            false
        }
    }
}

/** 从图片 URL 提取默认保存文件名与扩展名。 */
fun extractNovelImageFileNameAndExtension(url: String): Pair<String, String> {
    val cleanPath = url.substringBefore('?').substringBefore('#')
    val fullName = cleanPath.substringAfterLast('/').ifBlank { "novel_image.jpg" }
    val dotIndex = fullName.lastIndexOf('.')
    return if (dotIndex > 0 && dotIndex < fullName.lastIndex) {
        fullName.substring(0, dotIndex) to fullName.substring(dotIndex + 1).lowercase()
    } else {
        fullName to "jpg"
    }
}
