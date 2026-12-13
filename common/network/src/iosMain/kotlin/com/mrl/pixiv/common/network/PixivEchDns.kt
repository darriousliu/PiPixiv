package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException

internal class PixivEchDns(private val endpoint: String) {
    private val client = HttpClient(Darwin) {
        followRedirects = false
        engine {
            configureProxy(BypassSetting.Direct)
            configureRequest { setAllowsCellularAccess(true) }
        }
        install(HttpTimeout) { requestTimeoutMillis = DOH_TIMEOUT_SECONDS * 1_000L }
    }
    private val addressCache = PIXIV_BYPASS_HOSTS.associateWith { DnsTtlCache<Addresses>() }
    private val imageOriginAddressCache = PIXIV_IMAGE_HOSTS.associateWith { DnsTtlCache<Addresses>() }
    val configCache = PixivEchConfigCache(lookup = {
        try {
            decodePixivEchConfig(query(endpoint, PIXIV_ECH_CONFIG_HOST, "HTTPS"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (endpoint == BypassSetting.ECH.DEFAULT_DOH_URL) throw failure
            decodePixivEchConfig(query(BypassSetting.ECH.DEFAULT_DOH_URL, PIXIV_ECH_CONFIG_HOST, "HTTPS"))
        }
    })

    suspend fun addresses(host: String): Addresses = addressCache.getValue(host).get {
        resolveAddresses(
            alias = PIXIV_DNS_ALIASES.getValue(host),
            fallbackRaw = PIXIV_ECH_FALLBACKS[host],
            host = host,
        )
    }

    suspend fun imageOriginAddresses(host: String): Addresses = imageOriginAddressCache.getValue(host).get {
        resolveAddresses(
            alias = PIXIV_IMAGE_ORIGIN_DNS_ALIASES.getValue(host),
            fallbackRaw = PIXIV_IMAGE_ORIGIN_FALLBACKS[host],
            host = host,
        )
    }

    private suspend fun resolveAddresses(
        alias: String,
        fallbackRaw: String?,
        host: String,
    ): DnsCacheEntry<Addresses> {
        val resolved = try {
            decodePixivDnsAddresses(query(endpoint, alias, "A"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val doh = resolved?.value.orEmpty()
        val fallback = fallbackRaw.orEmpty().split(FALLBACK_ADDRESS_SEPARATOR)
            .filter { parseIpv4Bytes(it) != null }
        val sources = buildList {
            if (doh.isNotEmpty()) add(NetworkDiagnosticResolver.DOH)
            if (fallback.isNotEmpty()) add(NetworkDiagnosticResolver.FALLBACK)
        }
        val ips = (doh + fallback).distinct()
        if (ips.isEmpty()) throw IOException("No numeric IP addresses for $host")
        return DnsCacheEntry(Addresses(ips, sources), if (doh.isEmpty()) 5 else resolved?.ttlSeconds ?: 0)
    }

    fun close() = client.close()

    private suspend fun query(endpoint: String, name: String, type: String): String {
        val url = Url(endpoint)
        if (url.protocol != URLProtocol.HTTPS) throw IOException("DoH endpoint must use HTTPS")
        val response = client.get(url) {
            parameter("name", name)
            parameter("type", type)
            accept(ContentType("application", "dns-json"))
        }
        if (!response.status.isSuccess()) throw IOException("DoH request failed with HTTP ${response.status.value}")
        return response.bodyAsText()
    }

    data class Addresses(val ips: List<String>, val resolvers: List<NetworkDiagnosticResolver>)
}
