package com.mrl.pixiv.common.data.setting

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class BrowsingSettingsSerializationTest {
    private val json = Json {
        encodeDefaults = false
        ignoreUnknownKeys = true
    }

    @Test
    fun `old json settings use square search result layout`() {
        val decoded = json.decodeFromString<BrowsingSettings>(
            """
                {
                  "previewImageQuality": "HIGH",
                  "autoHidePreviewControls": false
                }
            """.trimIndent()
        )

        assertEquals(PreviewImageQuality.HIGH, decoded.previewImageQuality)
        assertEquals(SearchResultIllustLayout.SQUARE, decoded.searchResultIllustLayout)
        assertEquals(PictureDetailLayout.TWO_PANE, decoded.pictureDetailLayout)
        assertEquals(
            BrowsingSettings.DEFAULT_THREE_PANE_LEFT_FRACTION,
            decoded.pictureThreePaneLeftFraction,
        )
        assertEquals(
            BrowsingSettings.DEFAULT_THREE_PANE_RIGHT_FRACTION,
            decoded.pictureThreePaneRightFraction,
        )
        assertEquals(PreviewImageQuality.ORIGINAL, decoded.fullscreenImageQuality)
        assertEquals(true, decoded.fullscreenShowArrowButtons)
        assertEquals(FullscreenWheelAction.ZOOM, decoded.fullscreenWheelAction)
        assertEquals(FullscreenClickPagingMode.OFF, decoded.fullscreenClickPagingMode)
    }

    @Test
    fun `original aspect ratio and three pane settings round trip through json`() {
        val settings = BrowsingSettings(
            searchResultIllustLayout = SearchResultIllustLayout.ORIGINAL_ASPECT_RATIO,
            pictureDetailLayout = PictureDetailLayout.THREE_PANE,
            pictureThreePaneLeftFraction = 0.22f,
            pictureThreePaneRightFraction = 0.31f,
            fullscreenImageQuality = PreviewImageQuality.HIGH,
            fullscreenShowArrowButtons = false,
            fullscreenWheelAction = FullscreenWheelAction.PAGE,
            fullscreenClickPagingMode = FullscreenClickPagingMode.MOUSE_BUTTONS,
        )

        assertEquals(
            settings,
            json.decodeFromString<BrowsingSettings>(json.encodeToString(settings)),
        )
    }

    @Test
    fun `normalized clamps invalid three pane fractions safely`() {
        val invalid = BrowsingSettings(
            pictureThreePaneLeftFraction = Float.NaN,
            pictureThreePaneRightFraction = -0.5f,
        ).normalized()
        assertEquals(0.27f, invalid.pictureThreePaneLeftFraction, 0.001f)
        assertEquals(0f, invalid.pictureThreePaneRightFraction, 0.001f)

        val overflow = BrowsingSettings(
            pictureThreePaneLeftFraction = 0.6f,
            pictureThreePaneRightFraction = 0.6f,
        ).normalized()
        assertEquals(0.475f, overflow.pictureThreePaneLeftFraction, 0.001f)
        assertEquals(0.475f, overflow.pictureThreePaneRightFraction, 0.001f)
    }
}
