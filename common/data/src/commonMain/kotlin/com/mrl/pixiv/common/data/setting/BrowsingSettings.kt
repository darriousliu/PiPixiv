package com.mrl.pixiv.common.data.setting

import kotlinx.serialization.Serializable

@Serializable
data class BrowsingSettings(
    val previewImageQuality: PreviewImageQuality = PreviewImageQuality.MEDIUM,
    val autoHidePreviewControls: Boolean = true,
    val tapImageToOpenFullResolutionPreview: Boolean = true,
    val filterLongNovelTags: Boolean = false,
    val maxNovelTagLength: Int = DEFAULT_MAX_NOVEL_TAG_LENGTH,
    val maxNovelTagSegments: Int = DEFAULT_MAX_NOVEL_TAG_SEGMENTS,
    val searchResultIllustLayout: SearchResultIllustLayout = SearchResultIllustLayout.SQUARE,
    val pictureDetailLayout: PictureDetailLayout = PictureDetailLayout.TWO_PANE,
    val pictureThreePaneLeftFraction: Float = DEFAULT_THREE_PANE_LEFT_FRACTION,
    val pictureThreePaneRightFraction: Float = DEFAULT_THREE_PANE_RIGHT_FRACTION,
    val fullscreenImageQuality: PreviewImageQuality = PreviewImageQuality.ORIGINAL,
    val fullscreenShowArrowButtons: Boolean = true,
    val fullscreenWheelAction: FullscreenWheelAction = FullscreenWheelAction.ZOOM,
    val fullscreenClickPagingMode: FullscreenClickPagingMode = FullscreenClickPagingMode.OFF,
) {
    /** 将三栏分栏比例归一化到合法区间，避免历史损坏数据或非法浮点值导致布局异常。 */
    fun normalized(): BrowsingSettings {
        val (left, right) = normalizePictureThreePaneSplit(
            leftFraction = pictureThreePaneLeftFraction,
            rightFraction = pictureThreePaneRightFraction,
        )
        return if (
            left == pictureThreePaneLeftFraction &&
            right == pictureThreePaneRightFraction
        ) {
            this
        } else {
            copy(
                pictureThreePaneLeftFraction = left,
                pictureThreePaneRightFraction = right,
            )
        }
    }

    companion object {
        const val MIN_NOVEL_TAG_LIMIT = 1
        const val MAX_NOVEL_TAG_LIMIT = 999
        const val DEFAULT_MAX_NOVEL_TAG_LENGTH = 30
        const val DEFAULT_MAX_NOVEL_TAG_SEGMENTS = 5
        const val DEFAULT_THREE_PANE_LEFT_FRACTION = 0.27f
        const val DEFAULT_THREE_PANE_RIGHT_FRACTION = 0.27f
        private const val MAX_THREE_PANE_COMBINED_SIDE_FRACTION = 0.95f

        /** 归一化三栏左右比例：非有限值回退默认，双侧之和超限时按比例缩放到安全上限。 */
        fun normalizePictureThreePaneSplit(
            leftFraction: Float,
            rightFraction: Float,
        ): Pair<Float, Float> {
            val safeLeft = if (leftFraction.isFinite()) {
                leftFraction.coerceIn(0f, 1f)
            } else {
                DEFAULT_THREE_PANE_LEFT_FRACTION
            }
            val safeRight = if (rightFraction.isFinite()) {
                rightFraction.coerceIn(0f, 1f)
            } else {
                DEFAULT_THREE_PANE_RIGHT_FRACTION
            }
            val sum = safeLeft + safeRight
            return if (sum > MAX_THREE_PANE_COMBINED_SIDE_FRACTION) {
                val scale = MAX_THREE_PANE_COMBINED_SIDE_FRACTION / sum
                (safeLeft * scale) to (safeRight * scale)
            } else {
                safeLeft to safeRight
            }
        }
    }
}

@Serializable
enum class PictureDetailLayout {
    TWO_PANE,
    THREE_PANE,
}

@Serializable
enum class PreviewImageQuality {
    MEDIUM,
    HIGH,
    ORIGINAL,
}

@Serializable
enum class SearchResultIllustLayout {
    SQUARE,
    ORIGINAL_ASPECT_RATIO,
}

/** 桌面端全屏图片预览的鼠标滚轮行为。 */
@Serializable
enum class FullscreenWheelAction {
    ZOOM,
    PAGE,
}

/** 全屏图片预览的点击翻页模式。 */
@Serializable
enum class FullscreenClickPagingMode {
    OFF,
    EDGE_TAP,
    MOUSE_BUTTONS,
}
