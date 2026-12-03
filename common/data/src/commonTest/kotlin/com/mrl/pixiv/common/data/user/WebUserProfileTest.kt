package com.mrl.pixiv.common.data.user

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WebUserProfileTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `empty arrays and nulls decode as empty objects`() {
        val failed = json.decodeFromString<WebUserProfileResp>("""{"error":true,"message":"x","body":[]}""")
        assertTrue(failed.error)
        assertEquals(0L, failed.body.userId)

        val profile = json.decodeFromString<WebUserProfileResp>(
            """{"error":false,"body":{"userId":"11","social":[],"workspace":null,"gender":{"name":null}}}""",
        ).body
        assertEquals(11L, profile.userId)
        assertEquals(emptyMap(), profile.social)
        assertEquals(WebUserWorkspace(), profile.workspace)
    }

    @Test
    fun `web workspace maps to app workspace with large image first`() {
        val profile = json.decodeFromString<WebUserProfileResp>(
            """
            {"error":false,"body":{"userId":"3896348",
              "social":{"pawoo":{"url":"https://pawoo.net/a?provider=pixiv"}},
              "birthDay":{"name":"7月10日","privacyLevel":"0"},
              "workspace":{"userWorkspacePc":"买的","userWorkspaceComment":"备注",
                "wsUrl":"https://i.pximg.net/s.jpg","wsBigUrl":"https://i.pximg.net/b.jpg"}}}
            """.trimIndent(),
        ).body
        val workspace = profile.workspace.toWorkspace()

        assertEquals("https://pawoo.net/a?provider=pixiv", profile.social["pawoo"]?.url)
        assertEquals("7月10日", profile.birthDay?.name)
        assertEquals("买的", workspace.pc)
        assertEquals("备注", workspace.comment)
        assertEquals("https://i.pximg.net/b.jpg", workspace.workspaceImageURL)
    }
}
