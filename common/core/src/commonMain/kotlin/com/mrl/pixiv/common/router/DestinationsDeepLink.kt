package com.mrl.pixiv.common.router

import io.ktor.http.Url

sealed interface PixivLinkTarget {
    val id: Long
    val url: String

    data class Illust(override val id: Long) : PixivLinkTarget {
        override val url: String = "https://www.pixiv.net/artworks/$id"
    }

    data class Novel(
        override val id: Long,
        val translationTargetLanguage: String? = null,
    ) : PixivLinkTarget {
        override val url: String = "https://www.pixiv.net/novel/show.php?id=$id"
    }

    data class User(override val id: Long) : PixivLinkTarget {
        override val url: String = "https://www.pixiv.net/users/$id"
    }

    fun toDestination(): Destination = when (this) {
        is Illust -> Destination.PictureDeeplink(id)
        is Novel -> Destination.NovelDetail(id, translationTargetLanguage = translationTargetLanguage)
        is User -> Destination.ProfileDetail(id)
    }
}

object DestinationsDeepLink {
    private const val PIXIV_HOST = "https?://(?:www\\.)?pixiv\\.(?:net|me)"
    private const val OPTIONAL_PATH_PREFIX = "(?:/[^/\\s?#]+)*"

    private val illustFinder = Regex(
        pattern = "$PIXIV_HOST$OPTIONAL_PATH_PREFIX/artworks/([1-9]\\d*)",
        option = RegexOption.IGNORE_CASE,
    )
    private val userFinder = Regex(
        pattern = "$PIXIV_HOST$OPTIONAL_PATH_PREFIX/users/([1-9]\\d*)",
        option = RegexOption.IGNORE_CASE,
    )
    private val novelFinder = Regex(
        pattern = "$PIXIV_HOST$OPTIONAL_PATH_PREFIX/novel/show\\.php\\?(?:[^\\s#&]+&)*id=([1-9]\\d*)",
        option = RegexOption.IGNORE_CASE,
    )

    private val languagePrefix = Regex("[a-z]{2}(?:-[a-z]{2})?")

    /** 解析一个完整链接：`pixiv://` 应用链接，或 pixiv.net 上的作品、小说、用户页面。 */
    fun resolve(rawUrl: String): PixivLinkTarget? {
        val url = runCatching { Url(rawUrl.trim()) }.getOrNull() ?: return null
        if (!url.user.isNullOrEmpty() || !url.password.isNullOrEmpty()) return null
        val segments = url.encodedPath.split('/').filter { it.isNotEmpty() }
        fun id(value: String?) = value?.toLongOrNull()?.takeIf { it > 0 }
        return when (url.protocol.name) {
            "pixiv" -> {
                val id = id(segments.singleOrNull()) ?: return null
                when (url.host.lowercase()) {
                    "illusts", "illust" -> PixivLinkTarget.Illust(id)
                    "novels", "novel" -> PixivLinkTarget.Novel(
                        id = id,
                        translationTargetLanguage = url.parameters["translation"]?.trim()?.takeIf { it.isNotEmpty() },
                    )
                    "users", "user" -> PixivLinkTarget.User(id)
                    else -> null
                }
            }

            "http", "https" -> {
                val host = url.host.lowercase()
                if (host != "pixiv.net" && host != "www.pixiv.net") return null
                // 去掉 /en/ 这类语言前缀。
                val path = if (segments.firstOrNull()?.matches(languagePrefix) == true) segments.drop(1) else segments
                when {
                    path.size == 2 && path[0] == "artworks" -> id(path[1])?.let(PixivLinkTarget::Illust)
                    path.size == 2 && path[0] == "users" -> id(path[1])?.let(PixivLinkTarget::User)
                    path == listOf("novel", "show.php") -> id(url.parameters["id"])?.let(PixivLinkTarget::Novel)
                    path == listOf("member_illust.php") -> id(url.parameters["illust_id"])?.let(PixivLinkTarget::Illust)
                    path == listOf("member.php") -> id(url.parameters["id"])?.let(PixivLinkTarget::User)
                    else -> null
                }
            }

            else -> null
        }
    }

    fun findLinks(text: String): List<PixivLinkTarget> {
        if (text.isBlank()) return emptyList()

        return buildList {
            addMatches(text, illustFinder, PixivLinkTarget::Illust)
            addMatches(text, novelFinder, PixivLinkTarget::Novel)
            addMatches(text, userFinder, PixivLinkTarget::User)
        }
            .sortedBy(FoundLink::index)
            .map(FoundLink::target)
            .distinct()
    }

    private fun MutableList<FoundLink>.addMatches(
        text: String,
        regex: Regex,
        createTarget: (Long) -> PixivLinkTarget,
    ) {
        regex.findAll(text).forEach { match ->
            val id = match.groupValues[1].toLongOrNull() ?: return@forEach
            add(FoundLink(index = match.range.first, target = createTarget(id)))
        }
    }

    private data class FoundLink(
        val index: Int,
        val target: PixivLinkTarget,
    )
}
