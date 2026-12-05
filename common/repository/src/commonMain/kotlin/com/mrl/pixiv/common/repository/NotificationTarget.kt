package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.router.DestinationsDeepLink
import com.mrl.pixiv.common.router.PixivLinkTarget
import io.ktor.http.Url

sealed interface NotificationTarget {
    data class Illust(val id: Long) : NotificationTarget
    data class Novel(val id: Long) : NotificationTarget
    data class User(val id: Long) : NotificationTarget
    data class Web(val url: String) : NotificationTarget
}

/** Resolve complete trusted URLs, not a matching URL embedded inside an unrelated string. */
fun resolveNotificationTarget(raw: String?): NotificationTarget? {
    if (raw.isNullOrBlank()) return null
    val url = runCatching { Url(raw) }.getOrNull() ?: return null
    if (!url.user.isNullOrEmpty() || !url.password.isNullOrEmpty()) return null
    val isPixivScheme = url.protocol.name == "pixiv"
    if (!isPixivScheme && (url.protocol.name != "https" || url.port != 443)) return null
    when (val target = DestinationsDeepLink.resolve(raw)) {
        is PixivLinkTarget.Illust -> return NotificationTarget.Illust(target.id)
        is PixivLinkTarget.Novel -> return NotificationTarget.Novel(target.id)
        is PixivLinkTarget.User -> return NotificationTarget.User(target.id)
        null -> if (isPixivScheme) return null
    }
    val host = url.host.lowercase()
    if (host != "pixiv.net" && !host.endsWith(".pixiv.net") &&
        host != "pixivision.net" && host != "www.pixivision.net"
    ) return null
    return NotificationTarget.Web(raw)
}
