package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.serialize.JSON
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal data class PixivEchConfig(
    val bytes: ByteArray,
    val ttlSeconds: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PixivEchConfig) return false

        if (ttlSeconds != other.ttlSeconds) return false
        if (!bytes.contentEquals(other.bytes)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = ttlSeconds.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

internal class PixivEchConfigCache(
    private val lookup: suspend () -> PixivEchConfig,
    nanoTime: () -> Long = monotonicNanoTime(),
) {
    private val cache = DnsTtlCache<ByteArray>(nanoTime)

    suspend fun get(): ByteArray = cache.get {
        val refreshed = lookup()
        DnsCacheEntry(refreshed.bytes.copyOf(), refreshed.ttlSeconds)
    }.copyOf()

    suspend fun invalidate(rejected: ByteArray? = null) =
        cache.invalidate { rejected == null || it.contentEquals(rejected) }
}

internal data class DnsCacheEntry<T>(val value: T, val ttlSeconds: Long)

internal class DnsTtlCache<T>(private val nanoTime: () -> Long = monotonicNanoTime()) {
    private val mutex = Mutex()
    private var cached: DnsCacheEntry<T>? = null
    private var loadedAtNanos = 0L

    suspend fun get(lookup: suspend () -> DnsCacheEntry<T>): T = mutex.withLock {
        val current = cached
        if (current != null) {
            val elapsed = nanoTime() - loadedAtNanos
            if (elapsed >= 0 && elapsed < current.ttlSeconds.seconds.inWholeNanoseconds) {
                return@withLock current.value
            }
        }

        // 查询失败时不得复用过期配置。
        cached = null
        val refreshed = lookup()
        cached = refreshed
        loadedAtNanos = nanoTime()
        refreshed.value
    }

    suspend fun invalidate(predicate: (T) -> Boolean) = mutex.withLock {
        if (cached?.let { predicate(it.value) } == true) cached = null
    }
}

private fun monotonicNanoTime(): () -> Long {
    val start = TimeSource.Monotonic.markNow()
    return { start.elapsedNow().inWholeNanoseconds }
}

/**
 * 管理默认图片域名（i.pximg.net / s.pximg.net）在 Cloudflare ECH 与源站 No-SNI 之间的回退冷却状态。
 * Cloudflare ECH 失败且源站 No-SNI 成功时进入冷却，避免列表内每张图片重复等待 ECH 失败；冷却期满后自动重新探测 ECH。
 */
internal class PixivImageEchFallbackState(
    private val cooldownNanos: Long = IMAGE_ECH_FALLBACK_COOLDOWN_NANOS,
    private val nanoTime: () -> Long = monotonicNanoTime(),
) {
    @Volatile
    private var fallbackUntilNanos: Long = NO_COOLDOWN

    fun preferNoSni(): Boolean {
        val until = fallbackUntilNanos
        if (until == NO_COOLDOWN) return false
        val now = nanoTime()
        if (now < until) return true
        fallbackUntilNanos = NO_COOLDOWN
        return false
    }

    fun recordFallbackSuccess() {
        fallbackUntilNanos = nanoTime() + cooldownNanos
    }

    fun recordEchSuccess() {
        fallbackUntilNanos = NO_COOLDOWN
    }

    fun clearCooldown() {
        fallbackUntilNanos = NO_COOLDOWN
    }

    private companion object {
        const val NO_COOLDOWN = -1L
        val IMAGE_ECH_FALLBACK_COOLDOWN_NANOS = 10.minutes.inWholeNanoseconds
    }
}

// 图片经 Cloudflare ECH 返回这些状态码时，通常是边缘代理关闭或路由异常，可安全回退源站 No-SNI。
internal fun shouldFallbackPixivImageStatus(statusCode: Int): Boolean =
    statusCode == 403 || statusCode == 421 || statusCode in 500..599

internal fun isIdempotentImageMethod(method: String): Boolean =
    method.equals("GET", ignoreCase = true) || method.equals("HEAD", ignoreCase = true)

internal fun decodePixivEchConfig(body: String): PixivEchConfig {
    val response = try {
        JSON.decodeFromString<PixivDnsResponse>(body)
    } catch (exception: IllegalArgumentException) {
        throw IOException("Invalid ECH DNS response", exception)
    }
    if (response.status != 0) {
        throw IOException("ECH DNS query failed with status ${response.status}")
    }

    for ((data, type, ttlSeconds) in response.answers) {
        if (type != HTTPS_RECORD_TYPE) continue
        val match = ECH_PARAMETER.find(data) ?: continue
        val encoded = match.groups[1]?.value ?: match.groupValues[2]
        val bytes = try {
            Base64.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL).decode(encoded)
        } catch (exception: IllegalArgumentException) {
            throw IOException("Invalid ECH config encoding", exception)
        }
        if (!bytes.isSupportedEchConfigList() || ttlSeconds < 0) {
            throw IOException("Invalid or unsupported ECH config list")
        }
        return PixivEchConfig(bytes, ttlSeconds)
    }

    throw IOException("ECH DNS response contains no HTTPS ECH config")
}

private fun ByteArray.isSupportedEchConfigList(): Boolean {
    if (size < 6 || unsignedShort(0) != size - 2) return false
    var offset = 2
    var hasSupportedVersion = false
    while (offset < size) {
        if (size - offset < 4) return false
        val version = unsignedShort(offset)
        val length = unsignedShort(offset + 2)
        offset += 4
        if (length == 0 || length > size - offset) return false
        if (version == ECH_VERSION) hasSupportedVersion = true
        offset += length
    }
    return hasSupportedVersion
}

private fun ByteArray.unsignedShort(offset: Int): Int =
    ((this[offset].toInt() and 0xff) shl 8) or (this[offset + 1].toInt() and 0xff)

private const val HTTPS_RECORD_TYPE = 65
private const val ECH_VERSION = 0xfe0d
private val ECH_PARAMETER = Regex("""(?:^|\s)ech=(?:"([A-Za-z0-9+/=]+)"|([A-Za-z0-9+/=]+))(?=\s|$)""")
