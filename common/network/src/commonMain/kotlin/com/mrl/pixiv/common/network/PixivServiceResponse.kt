package com.mrl.pixiv.common.network

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.util.PixivServiceException
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private val maintenanceMarkers = listOf("maintenance", "メンテナンス")

/**
 * Pixiv 维护或服务器出错时抛出 [PixivServiceException]，避免错误响应被当作空数据解码。
 *
 * - 503 一律视为维护：后端返回带 `error` 的 JSON，网关层全站维护时返回 HTML 公告页。
 * - 其他 5xx 只有响应内容提到维护时才算维护，否则按服务器错误处理。
 * - 其余 4xx 仍交给调用方按原有方式处理，例如 OAuth 的 `invalid_grant`。
 */
internal suspend fun HttpResponse.throwIfPixivUnavailable() {
    val html = contentType()?.match(ContentType.Text.Html) == true
    if (status.isSuccess() && !html) return
    val text = try {
        bodyAsText()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        ""
    }
    val maintenance = status == HttpStatusCode.ServiceUnavailable ||
        maintenanceMarkers.any { text.contains(it, ignoreCase = true) }
    if (!maintenance && status.value < 500) return
    // HTML 公告页只记录状态码；JSON 则保留 error.message / user_message 便于排查。
    val serverMessage = if (html) null else text.pixivErrorMessage()
    Logger.w(tag = "PixivService") {
        "HTTP ${status.value} ${call.request.url.host}, maintenance=$maintenance, message=$serverMessage"
    }
    throw PixivServiceException(status.value, isMaintenance = maintenance, serverMessage = serverMessage)
}

/** 读取 App API `{"error":{"message","user_message"}}`，兼容 OAuth 的 `{"error":"..."}`。 */
private fun String.pixivErrorMessage(): String? {
    val error = try {
        (Json.parseToJsonElement(this) as? JsonObject)?.get("error")
    } catch (_: SerializationException) {
        null
    }
    val parts = when (error) {
        is JsonObject -> listOf("message", "user_message").map { (error[it] as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> listOf(error.contentOrNull)
        else -> emptyList()
    }
    return parts.filterNotNull().filter(String::isNotBlank).joinToString(" / ").ifEmpty { null }
}
