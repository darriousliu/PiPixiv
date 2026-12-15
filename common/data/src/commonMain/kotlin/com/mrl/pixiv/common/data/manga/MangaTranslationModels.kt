package com.mrl.pixiv.common.data.manga

import kotlinx.serialization.Serializable

/** 漫画阅读方向（用于气泡排序与阅读顺序列表展示）。 */
@Serializable
enum class MangaReadingDirection {
    /** 传统日漫从右到左。 */
    RTL,

    /** 从左到右。 */
    LTR,
}

/** 根据实测 Pixiv `illust_book_style` 推断漫画初始阅读方向（1=右開き RTL，2=左開き LTR，0/3 按默认回退）。 */
fun resolveInitialMangaReadingDirection(
    illustBookStyle: Int,
    fallback: MangaReadingDirection = MangaReadingDirection.RTL,
): MangaReadingDirection = when (illustBookStyle) {
    1 -> MangaReadingDirection.RTL
    2 -> MangaReadingDirection.LTR
    else -> fallback
}

/** 漫画翻译管线模式。 */
@Serializable
enum class MangaTranslationMode {
    VLM,
    OCR_ONLINE_TEXT,
}

/** 单个气泡或文本块的视觉表面样式。 */
@Serializable
enum class MangaBubbleSurfaceStyle {
    /** 均匀底色气泡（白底、黑底或纯色底），直接绘制高不透明度覆盖色块。 */
    SOLID_BUBBLE,

    /** 复杂背景上的无框字或拟声词，使用半透明磨砂卡片以保证文字可读。 */
    TRANSLUCENT_SCRIM,
}

/** 整页漫画译文的推荐展示形态。 */
@Serializable
enum class MangaDisplayHint {
    /** 坐标可靠，可直接叠加渲染在漫画图上。 */
    OVERLAY,

    /** 定位未达标、坐标自检异常或为超长条图，默认展开阅读顺序译文列表面板。 */
    LIST_PANEL,
}

/** 相对整页宽高的 `0f..1f` 归一化矩形（与加载画质及缩放比例解耦）。 */
@Serializable
data class MangaNormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val area: Float get() = width * height
    val isValid: Boolean
        get() = left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite() &&
            left >= 0f && top >= 0f && right <= 1f && bottom <= 1f &&
            right > left && bottom > top
}

/** 单个已分析并带配色建议的漫画译文块。 */
@Serializable
data class MangaTranslatedBlock(
    val id: Int,
    val sourceText: String = "",
    val translatedText: String,
    /** 相对整页的 0..1 归一化矩形；纯列表模式回退时可为 null。 */
    val rect: MangaNormalizedRect? = null,
    val surfaceStyle: MangaBubbleSurfaceStyle = MangaBubbleSurfaceStyle.SOLID_BUBBLE,
    /** 覆盖层背景 ARGB 颜色。 */
    val backgroundArgb: Int = DEFAULT_LIGHT_BG_ARGB,
    /** 覆盖层前景文字 ARGB 颜色。 */
    val textArgb: Int = DEFAULT_DARK_TEXT_ARGB,
) {
    companion object {
        const val DEFAULT_LIGHT_BG_ARGB: Int = 0xFFFFFFFF.toInt()
        const val DEFAULT_DARK_TEXT_ARGB: Int = 0xFF141414.toInt()
        const val DEFAULT_DARK_BG_ARGB: Int = 0xFF141418.toInt()
        const val DEFAULT_LIGHT_TEXT_ARGB: Int = 0xFFF8FAFC.toInt()
    }
}

/** 持久化在 `manga_page_translation.blocksJson` 中的结构化载荷。 */
@Serializable
data class MangaPageBlocksPayload(
    val version: Int = CURRENT_VERSION,
    val displayHint: MangaDisplayHint = MangaDisplayHint.OVERLAY,
    val fallbackReason: String? = null,
    val isLongStrip: Boolean = false,
    val blocks: List<MangaTranslatedBlock> = emptyList(),
    /** 扫描双页须先读完一侧，再进入另一侧。 */
    val isSpread: Boolean = false,
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

/** 默认使用本地 OCR 后发送文字，翻页预译需手动开启。 */
@Serializable
data class MangaTranslationSettings(
    val prefetchEnabled: Boolean = false,
    val prefetchPageCount: Int = DEFAULT_PREFETCH_PAGES,
    val preferredMode: MangaTranslationMode = MangaTranslationMode.OCR_ONLINE_TEXT,
    /** 在线 VLM 模式下，若本地检测器就绪则自动叠加 Set-of-Mark（SoM）编号锚框提升气泡定位精度。 */
    val useLocalSomAnchors: Boolean = true,
    /** 图片详情页触发翻译时是否使用原图；关闭时按「设置 > 浏览 > 预览图片质量」所选画质取图。 */
    val detailUseOriginalImage: Boolean = true,
) {
    /** 本地识别不可用时只提示选择，绝不擅自切换为发送图片。 */
    fun availableMode(isLocalOcrAvailable: Boolean): MangaTranslationMode? =
        preferredMode.takeIf { it == MangaTranslationMode.VLM || isLocalOcrAvailable }

    val safePrefetchPageCount: Int
        get() = prefetchPageCount.coerceIn(MIN_PREFETCH_PAGES, MAX_PREFETCH_PAGES)

    companion object {
        const val MIN_PREFETCH_PAGES = 1
        const val DEFAULT_PREFETCH_PAGES = 2
        const val MAX_PREFETCH_PAGES = 5
    }
}
