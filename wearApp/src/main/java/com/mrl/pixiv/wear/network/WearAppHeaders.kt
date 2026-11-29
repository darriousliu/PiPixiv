package com.mrl.pixiv.wear.network

import android.os.Build
import com.mrl.pixiv.common.data.Constants
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.headers
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.alternativeParsing
import kotlinx.datetime.format.char
import kotlinx.datetime.offsetIn
import kotlinx.datetime.toLocalDateTime
import java.security.MessageDigest
import java.util.Locale
import kotlin.time.Clock

/**
 * 负责为 Pixiv App API 请求装配必需的请求头。
 *
 * Pixiv 会校验 `X-Client-Hash`（等于 `X-Client-Time` 拼接固定盐值后的 MD5），
 * 签名或时间格式不一致都会导致 403。这里与手机端保持一致。
 */
object WearAppHeaders {

    /** `X-Client-Time` 使用的 ISO8601 时间格式，允许秒以下精度缺失。 */
    private val iso8601DateTimeFormat = LocalDateTime.Format {
        date(LocalDate.Formats.ISO)
        alternativeParsing({ char('t') }) { char('T') }
        hour()
        char(':')
        minute()
        char(':')
        second()
    }

    /** 应用版本号，需与手机端保持一致，否则部分接口会返回不兼容数据。 */
    private const val APP_VERSION = "6.158.0"

    /**
     * 计算 `X-Client-Hash`：对 `时间 + 盐值` 取 MD5 并转成小写十六进制。
     */
    private fun hashClientTime(isoDate: String): String {
        val digest = MessageDigest.getInstance("MD5")
            .digest("$isoDate${Constants.HashSalt}".toByteArray())
        return digest.joinToString("") { byte ->
            "%02x".format(byte.toInt() and 0xFF)
        }
    }

    /**
     * 为请求追加公共 App 请求头与鉴权头。
     *
     * @param accessToken 待使用的访问令牌，为空时不写入 `Authorization`。
     */
    fun applyTo(
        builder: HttpRequestBuilder,
        accessToken: String?,
    ) {
        val instantNow = Clock.System.now()
        val timeZone = TimeZone.currentSystemDefault()
        val isoDate = buildString {
            append(instantNow.toLocalDateTime(timeZone).format(iso8601DateTimeFormat))
            append(instantNow.offsetIn(timeZone))
        }
        val locale = Locale.getDefault()

        builder.headers {
            remove("User-Agent")
            set(
                "User-Agent",
                "PixivAndroidApp/$APP_VERSION (Android ${Build.VERSION.RELEASE}; ${Build.MODEL})",
            )
            set("Accept-Language", "${locale.language}_${locale.country}")
            set("App-Accept-Language", appAcceptLanguage(locale))
            set("App-OS", "android")
            set("App-OS-Version", Build.VERSION.RELEASE)
            set("App-Version", APP_VERSION)
            set("X-Client-Time", isoDate)
            set("X-Client-Hash", hashClientTime(isoDate))
            if (!accessToken.isNullOrEmpty()) {
                set("Authorization", "Bearer $accessToken")
            }
        }
    }

    /**
     * 把系统语言映射为 Pixiv App 接受的 `App-Accept-Language` 取值。
     */
    private fun appAcceptLanguage(locale: Locale): String =
        when (val language = locale.language.lowercase()) {
            "zh" -> if (locale.country.equals("CN", ignoreCase = true)) "zh-hans" else "zh-hant"
            "ja", "ko", "es" -> language
            else -> "en"
        }
}
