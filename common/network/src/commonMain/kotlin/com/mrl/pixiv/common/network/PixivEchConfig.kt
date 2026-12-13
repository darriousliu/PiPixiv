package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.serialize.JSON
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlin.io.encoding.Base64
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
    private var inFlight: CompletableDeferred<Outcome<T>>? = null

    suspend fun get(lookup: suspend () -> DnsCacheEntry<T>): T {
        while (true) {
            val (isLeader, deferred) = mutex.withLock {
                val current = cached
                if (current != null) {
                    val elapsed = nanoTime() - loadedAtNanos
                    if (elapsed >= 0 && elapsed < current.ttlSeconds.seconds.inWholeNanoseconds) {
                        return current.value
                    }
                }
                // 查询失败时不得复用过期配置。
                cached = null
                val existing = inFlight
                if (existing != null) {
                    false to existing
                } else {
                    val created = CompletableDeferred<Outcome<T>>()
                    inFlight = created
                    true to created
                }
            }

            if (!isLeader) {
                when (val outcome = deferred.await()) {
                    is Outcome.Value -> return outcome.value
                    is Outcome.Failure -> throw wrapSharedFailure(outcome.error)
                    // 发起者被取消时，仍存活的等待者重新进入循环再尝试查询。
                    Outcome.LeaderCancelled -> continue
                }
            }

            var outcome: Outcome<T> = Outcome.LeaderCancelled
            try {
                val refreshed = lookup()
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (inFlight === deferred) {
                            inFlight = null
                            cached = refreshed
                            loadedAtNanos = nanoTime()
                        }
                    }
                }
                outcome = Outcome.Value(refreshed.value)
                return refreshed.value
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (inFlight === deferred) {
                            inFlight = null
                        }
                    }
                }
                outcome = Outcome.LeaderCancelled
                throw cancelled
            } catch (failure: Throwable) {
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (inFlight === deferred) {
                            inFlight = null
                        }
                    }
                }
                outcome = Outcome.Failure(failure)
                throw failure
            } finally {
                deferred.complete(outcome)
            }
        }
    }

    suspend fun invalidate(predicate: (T) -> Boolean) = mutex.withLock {
        if (cached?.let { predicate(it.value) } == true) {
            cached = null
        }
    }

    private fun wrapSharedFailure(error: Throwable): Throwable = when (error) {
        is IOException -> IOException(error.message ?: "DNS lookup failed", error)
        else -> error
    }

    private sealed interface Outcome<out T> {
        data class Value<T>(val value: T) : Outcome<T>
        data class Failure(val error: Throwable) : Outcome<Nothing>
        data object LeaderCancelled : Outcome<Nothing>
    }
}

private fun monotonicNanoTime(): () -> Long {
    val start = TimeSource.Monotonic.markNow()
    return { start.elapsedNow().inWholeNanoseconds }
}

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
