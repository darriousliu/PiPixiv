package com.mrl.pixiv.login.oauth

import com.mrl.pixiv.common.serialize.JSON
import io.ktor.http.Cookie
import io.ktor.util.date.GMTDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 清理并解析 Cookie 导出 JSON（支持 Cookie-Editor / EditThisCookie 的数组格式及单条 Cookie 对象）。
 *
 * 移动端粘贴或跨应用复制常引入缩进空白、非 ASCII 空白（如 NBSP、全角空格、行分隔符）、零宽/BOM 字符、
 * Markdown 转义下划线（`\_`）或字符串内意外换行；本函数仅在 JSON 字符串外部移除空白与不可见格式字符，
 * 同时保留引号内的有效值语义。
 */
internal fun parseCookieJson(raw: String): List<Cookie> {
    val sanitized = sanitizeCookieJson(raw)
    require(sanitized.isNotEmpty()) { "Cookie JSON 不能为空" }
    val root = JSON.parseToJsonElement(sanitized)
    val objects = when (root) {
        is JsonArray -> root.map { it.jsonObject }
        is JsonObject -> listOf(root)
        else -> throw IllegalArgumentException("Cookie JSON 根节点必须为数组或对象")
    }
    require(objects.isNotEmpty()) { "Cookie 列表为空" }
    return objects.map(::parseCookieObject)
}

internal fun sanitizeCookieJson(raw: String): String = buildString(raw.length) {
    var inString = false
    var escaped = false
    for (ch in raw) {
        if (inString) {
            if (escaped) {
                if (ch == '_') {
                    // 兼容部分聊天或 Markdown 复制时产生的非法 JSON 转义 `\_`
                    append('_')
                } else {
                    append('\\')
                    append(ch)
                }
                escaped = false
            } else {
                when (ch) {
                    '\\' -> escaped = true
                    '"' -> {
                        append('"')
                        inString = false
                    }
                    // 原始未转义换行在标准 JSON 字符串与 HTTP Cookie 中均非法，多由移动端软折行带入
                    '\r', '\n' -> Unit
                    else -> append(ch)
                }
            }
        } else {
            if (ch.isIgnorableJsonWhitespace()) continue
            if (ch == '"') inString = true
            append(ch)
        }
    }
    if (escaped) {
        append('\\')
    }
}

private fun parseCookieObject(obj: JsonObject): Cookie = Cookie(
    name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
    value = obj["value"]?.jsonPrimitive?.contentOrNull.orEmpty(),
    expires = obj["expirationDate"]?.jsonPrimitive?.doubleOrNull?.let { GMTDate((it * 1000).toLong()) },
    domain = obj["domain"]?.jsonPrimitive?.contentOrNull.orEmpty(),
    path = obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty(),
    secure = obj["secure"]?.jsonPrimitive?.booleanOrNull ?: false,
    httpOnly = obj["httpOnly"]?.jsonPrimitive?.booleanOrNull ?: false,
)

private fun Char.isIgnorableJsonWhitespace(): Boolean =
    isWhitespace() ||
        this == '\u00A0' ||
        this == '\u0085' ||
        this == '\u2007' ||
        this == '\u202F' ||
        this == '\uFEFF' ||
        this in '\u200B'..'\u200D' ||
        this == '\u2060'
