package com.mrl.pixiv.login.oauth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CookieParserTest {
    @Test
    fun parsesPrettyPrintedAndFlattenedCookieEditorJson() {
        val pretty = """
            [
                {
                    "domain": ".pixiv.net",
                    "expirationDate": 1769123456.789,
                    "hostOnly": false,
                    "httpOnly": true,
                    "name": "PHPSESSID",
                    "path": "/",
                    "sameSite": "lax",
                    "secure": true,
                    "session": false,
                    "storeId": null,
                    "value": "12345678_AbCdEf"
                }
            ]
        """.trimIndent()

        // 模拟在移动端单行输入框粘贴时换行被压扁、缩进空白残留的场景
        val flattened = pretty.replace("\n", "    ")

        listOf(pretty, flattened).forEach { input ->
            val cookies = parseCookieJson(input)
            assertEquals(1, cookies.size)
            val cookie = cookies.single()
            assertEquals("PHPSESSID", cookie.name)
            assertEquals("12345678_AbCdEf", cookie.value)
            assertEquals(".pixiv.net", cookie.domain)
            assertEquals("/", cookie.path)
            assertTrue(cookie.secure)
            assertTrue(cookie.httpOnly)
            assertEquals(1769123456789L, cookie.expires?.timestamp)
        }
    }

    @Test
    fun parsesNonAsciiWhitespaceInvisibleCharsEscapedUnderscoreAndSingleObject() {
        val messy = buildString {
            append('\uFEFF')
            append("[\u00A0\u3000\u200B\u2028")
            append("{\u00A0\t")
            append("\"name\":\u00A0\"PHPSESSID\",")
            append("\u2029\"value\": \"12345\\_abc\ndef\",")
            append("\"domain\": null,")
            append("\"path\": \"/\",")
            append("\"expirationDate\": null,")
            append("\"secure\": true,")
            append("\"httpOnly\": false")
            append("}\u00A0]\u200B")
        }

        val cookies = parseCookieJson(messy)
        assertEquals(1, cookies.size)
        val cookie = cookies.single()
        assertEquals("PHPSESSID", cookie.name)
        assertEquals("12345_abcdef", cookie.value)
        assertEquals("", cookie.domain)
        assertNull(cookie.expires)

        // 保留引号内合法的转义反斜杠与空格，同时支持单条对象格式
        val singleObject = """{"name": "p_b_id", "value": "a\\_b c", "domain": ".pixiv.net"}"""
        val single = parseCookieJson(singleObject).single()
        assertEquals("p_b_id", single.name)
        assertEquals("a\\_b c", single.value)
    }

    @Test
    fun rejectsEmptyOrMalformedCookieJson() {
        assertFailsWith<IllegalArgumentException> { parseCookieJson(" \u00A0\n\t ") }
        assertFailsWith<IllegalArgumentException> { parseCookieJson("[]") }
        assertFailsWith<Exception> { parseCookieJson("not json") }
    }
}
