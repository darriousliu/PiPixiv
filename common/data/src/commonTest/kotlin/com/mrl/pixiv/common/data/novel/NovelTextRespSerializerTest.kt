package com.mrl.pixiv.common.data.novel

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NovelTextRespSerializerTest {
    private val json = Json {
        ignoreUnknownKeys = true
    }

    @Test
    fun configuredJsonIsUsedForNestedIllustrationsAndImages() {
        val response = json.decodeFromString<NovelTextResp>(
            novelJson(
                illusts = """
                    {
                      "1": {
                        "unknown_wrapper_field": true,
                        "illust": {
                          "unknown_illust_field": true,
                          "images": {
                            "small": "small.jpg",
                            "medium": "medium.jpg",
                            "unknown_image_field": true
                          }
                        }
                      }
                    }
                """.trimIndent(),
                images = """
                    {
                      "2": {
                        "novelImageId": "2",
                        "sl": "private",
                        "unknown_image_field": true,
                        "urls": {
                          "240mw": "240.jpg",
                          "unknown_url_field": true
                        }
                      }
                    }
                """.trimIndent(),
            )
        )

        assertEquals("small.jpg", response.illusts?.get("1")?.illust?.images?.small)
        assertEquals("240.jpg", response.images?.get("2")?.urls?.the240Mw)
    }

    @Test
    fun nullAndArrayShapesRemainSupported() {
        val nullResponse = json.decodeFromString<NovelTextResp>(
            novelJson(illusts = "null", images = "null")
        )
        val arrayResponse = json.decodeFromString<NovelTextResp>(
            novelJson(illusts = "[]", images = "[]")
        )

        assertNull(nullResponse.illusts)
        assertNull(nullResponse.images)
        assertNull(arrayResponse.illusts)
        assertNull(arrayResponse.images)
    }

    @Test
    fun nullIllustrationEntryIsPreserved() {
        val response = json.decodeFromString<NovelTextResp>(
            novelJson(
                illusts = """{"1":{"illust":null}}""",
                images = "{}",
            )
        )

        assertEquals(mapOf("1" to null), response.illusts)
    }

    @Test
    fun hiddenSeriesNovelWithoutTitleAndCoverIsDecoded() {
        val response = json.decodeFromString<NovelTextResp>(
            novelJson(
                illusts = "[]",
                images = "[]",
                seriesNavigation = """
                    {
                      "nextNovel": {"id": 8, "viewable": false, "viewableMessage": "hidden", "contentOrder": "8", "title": null, "coverUrl": null},
                      "prevNovel": {"id": 6, "viewable": true, "contentOrder": "6", "title": "#6", "coverUrl": "cover.jpg", "viewableMessage": null}
                    }
                """.trimIndent(),
            )
        )

        assertEquals("body", response.text)
        assertEquals(8L, response.seriesNavigation?.nextNovel?.id)
        assertNull(response.seriesNavigation?.nextNovel?.title)
        assertEquals("#6", response.seriesNavigation?.prevNovel?.title)
    }

    private fun novelJson(
        illusts: String,
        images: String,
        seriesNavigation: String = "null",
    ) = """
        {
          "id": "100",
          "title": "title",
          "userId": "10",
          "coverUrl": "cover.jpg",
          "tags": [],
          "caption": "",
          "cdate": "",
          "rating": {"like": 0, "bookmark": 0, "view": 0},
          "text": "body",
          "illusts": $illusts,
          "images": $images,
          "seriesNavigation": $seriesNavigation,
          "unknown_root_field": true
        }
    """.trimIndent()
}
