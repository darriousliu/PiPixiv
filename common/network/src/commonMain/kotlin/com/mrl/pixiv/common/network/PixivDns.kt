package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.Constants.API_HOST
import com.mrl.pixiv.common.data.Constants.AUTH_HOST
import com.mrl.pixiv.common.data.Constants.IMAGE_HOST
import com.mrl.pixiv.common.data.Constants.STATIC_IMAGE_HOST
import com.mrl.pixiv.common.data.Constants.WEB_HOST
import com.mrl.pixiv.common.serialize.JSON
import kotlinx.io.IOException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal const val PIXIV_ECH_CONFIG_HOST = "cloudflare-ech.com"
internal const val PIXIV_API_DNS_ALIAS = "$API_HOST.cdn.cloudflare.net"
internal const val PIXIV_AUTH_DNS_ALIAS = "$AUTH_HOST.cdn.cloudflare.net"
internal const val PIXIV_WEB_DNS_ALIAS = "$WEB_HOST.cdn.cloudflare.net"
internal val PIXIV_ECH_HOSTS = setOf(API_HOST, AUTH_HOST, WEB_HOST)
internal val PIXIV_NO_SNI_HOSTS = setOf(IMAGE_HOST, STATIC_IMAGE_HOST)
internal val PIXIV_BYPASS_HOSTS = PIXIV_ECH_HOSTS + PIXIV_NO_SNI_HOSTS
internal val PIXIV_DNS_ALIASES = mapOf(
    // API、OAuth 与网站各走自己的 CDN 入口，网站源站会拒绝 API 请求并返回 421/403。
    API_HOST to PIXIV_API_DNS_ALIAS,
    AUTH_HOST to PIXIV_AUTH_DNS_ALIAS,
    WEB_HOST to PIXIV_WEB_DNS_ALIAS,
    IMAGE_HOST to "$IMAGE_HOST.cdn.cloudflare.net",
    STATIC_IMAGE_HOST to "$STATIC_IMAGE_HOST.cdn.cloudflare.net",
)

internal const val DOH_TIMEOUT_SECONDS = 5
internal val FALLBACK_ADDRESS_SEPARATOR = Regex("[,\\s]+")

@Serializable
internal data class PixivDnsResponse(
    @SerialName("Status") val status: Int = -1,
    @SerialName("Answer") val answers: List<PixivDnsAnswer> = emptyList(),
)

@Serializable
internal data class PixivDnsAnswer(
    val data: String,
    val type: Int,
    @SerialName("TTL") val ttlSeconds: Long = 0,
)

internal class PixivDnsStatusException(status: Int) : IOException("DoH query failed with status $status")

internal fun decodePixivDnsAddresses(body: String): DnsCacheEntry<List<String>> {
    val response = JSON.decodeFromString<PixivDnsResponse>(body)
    if (response.status != 0) throw PixivDnsStatusException(response.status)

    val addresses = LinkedHashSet<String>()
    var ttl = Long.MAX_VALUE
    for (answer in response.answers) {
        if (answer.type != 1) continue
        val address = parseIpv4Bytes(answer.data) ?: continue
        addresses.add(address.joinToString(".") { (it.toInt() and 0xff).toString() })
        ttl = minOf(ttl, answer.ttlSeconds.coerceAtLeast(0))
    }
    return DnsCacheEntry(addresses.toList(), if (addresses.isEmpty()) 0 else ttl)
}

internal fun parseIpv4Bytes(value: String): ByteArray? {
    val octets = value.split('.')
    if (octets.size != 4) return null
    return ByteArray(octets.size) { index ->
        val octet = octets[index]
        if (octet.isEmpty() || octet.any { !it.isDigit() }) return null
        val number = octet.toIntOrNull()?.takeIf { it in 0..255 } ?: return null
        number.toByte()
    }
}
