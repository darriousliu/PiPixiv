package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.data.manga.MangaBubbleSurfaceStyle
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import com.mrl.pixiv.common.util.DefaultPlatformImageCodec
import com.mrl.pixiv.common.util.MangaBakeOverlayBlock
import com.mrl.pixiv.common.util.PlatformImageCodec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single

/**
 * 原分辨率漫画译图烘焙器。
 *
 * 读取原图完整字节流并将带有有效归一化坐标的译文气泡烘焙为无损 PNG，
 * 保证导出图像素宽高与原图完全一致，不经过 1568px 降采样。
 */
class MangaImageBaker internal constructor(
    private val imageLoader: MangaPageImageLoader,
    private val imageCodec: PlatformImageCodec = DefaultPlatformImageCodec,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    /** 下载（或复用缓存）指定页原图并烘焙为原分辨率无损 PNG 字节数组。 */
    suspend fun bakePageToPng(
        illustId: Long,
        pageIndex: Int,
        imageUrl: String,
        blocks: List<MangaTranslatedBlock>,
        allowNetwork: Boolean = true,
    ): ByteArray {
        // 导出只接受原图，预览图即使已缓存也不能替代原图。
        require(imageUrl.isNotBlank())
        val rawImageBytes = imageLoader.loadImageBytes(
            illustId = illustId,
            pageIndex = pageIndex,
            imageUrl = imageUrl,
            allowNetwork = allowNetwork,
        )
        return withContext(computeDispatcher) {
            bakeBytesToPng(rawImageBytes, blocks)
        }
    }

    /** 将已有原图字节流与译文气泡块烘焙为原分辨率无损 PNG。 */
    fun bakeBytesToPng(
        imageBytes: ByteArray,
        blocks: List<MangaTranslatedBlock>,
    ): ByteArray {
        val overlayBlocks = blocks.mapNotNull { block ->
            val rect = block.rect ?: return@mapNotNull null
            if (!rect.isValid) return@mapNotNull null
            val text = block.translatedText.trim()
            if (text.isEmpty()) return@mapNotNull null
            MangaBakeOverlayBlock(
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom,
                translatedText = text,
                backgroundArgb = block.backgroundArgb,
                textArgb = block.textArgb,
                drawScrimBorder = block.surfaceStyle == MangaBubbleSurfaceStyle.TRANSLUCENT_SCRIM,
            )
        }
        return imageCodec.bakeMangaTranslationPng(imageBytes, overlayBlocks)
    }
}

@Single
fun provideMangaImageBaker(
    imageLoader: MangaPageImageLoader,
): MangaImageBaker = MangaImageBaker(imageLoader = imageLoader)
