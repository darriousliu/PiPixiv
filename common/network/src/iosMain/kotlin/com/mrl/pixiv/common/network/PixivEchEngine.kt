@file:OptIn(io.ktor.utils.io.InternalAPI::class)

package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.callContext
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinClientEngineConfig
import io.ktor.client.engine.mergeHeaders
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLProtocol
import io.ktor.http.content.OutgoingContent
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readBuffer
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.readByteArray
import platform.Foundation.NSLock

internal class PixivEchEngineConfig : HttpClientEngineConfig() {
    var bypassSetting: BypassSetting = BypassSetting.System
    var usePixivEch: Boolean = false
    var darwinConfig: DarwinClientEngineConfig.() -> Unit = {}
    var trace: NetworkDiagnosticTrace? = null
    var echConfigOverride: ByteArray? = null
}

internal class PixivEchEngine(override val config: PixivEchEngineConfig) : HttpClientEngineBase("pixiv-ech") {
    private val echSetting = (config.bypassSetting as? BypassSetting.ECH).takeIf { config.usePixivEch }
    private val dns = echSetting?.let { PixivEchDns(it.url) }
    private val native = echSetting?.let { createPixivEchTransport() }
    private val transportLock = NSLock()
    private var closed = false
    private var noSniNative: PixivEchTransport? = null
    private val imageFallbackState = PixivImageEchFallbackState()
    private val darwin = Darwin.create {
        configureProxy(config.bypassSetting)
        configureRequest { setAllowsCellularAccess(true) }
        config.darwinConfig(this)
    }

    override val supportedCapabilities = darwin.supportedCapabilities

    override suspend fun execute(data: HttpRequestData): HttpResponseData {
        val resolver = dns ?: return darwin.execute(data)
        val host = data.url.host.lowercase().removeSuffix(".")
        if (host !in PIXIV_BYPASS_HOSTS) return darwin.execute(data)
        if (data.url.protocol != URLProtocol.HTTPS) throw IOException("Pixiv TLS routes require HTTPS")

        val context = callContext()
        val start = GMTDate()
        val headers = buildString {
            mergeHeaders(data.headers, data.body) { name, value ->
                require(value.none { it == '\r' || it == '\n' || it == '\u0000' }) { "Invalid HTTP header value" }
                append(name).append(':').append(value).append('\n')
            }
        }
        val body = data.body.buffered()
        val timeout = data.getCapabilityOrNull(HttpTimeoutCapability)
        val isManagedImage = host in PIXIV_IMAGE_HOSTS && isIdempotentImageMethod(data.method.value)

        suspend fun executeOnRoute(policy: PixivTlsPolicy): NativeResponse {
            val route = try {
                if (policy == PixivTlsPolicy.ECH) {
                    resolver.addresses(host)
                } else {
                    resolver.imageOriginAddresses(host)
                }
            } catch (failure: IOException) {
                config.trace?.record(
                    NetworkDiagnosticEvent(NetworkDiagnosticStage.DNS, NetworkDiagnosticEventStatus.FAILED, host)
                )
                throw failure
            }
            config.trace?.record(
                NetworkDiagnosticEvent(
                    NetworkDiagnosticStage.DNS, NetworkDiagnosticEventStatus.SUCCEEDED, host,
                    addresses = route.ips, resolvers = route.resolvers,
                )
            )
            val configOverride = config.echConfigOverride
            val transport = if (policy == PixivTlsPolicy.ECH) {
                checkNotNull(native)
            } else {
                getOrCreateNoSniTransport()
            }

            suspend fun send(): NativeResponse {
                val ech = if (policy == PixivTlsPolicy.ECH) {
                    configOverride ?: resolver.configCache.get()
                } else {
                    byteArrayOf()
                }
                var call: NativeCall? = null
                try {
                    // 回调只复制 C 数据，由 Kotlin 调度器恢复协程。
                    val head = withContext<NativeHead>(Dispatchers.Default) {
                        suspendCancellableCoroutine { continuation ->
                            call = transport.start(
                                data, host, route.ips, policy, ech, headers, body,
                                timeout?.connectTimeoutMillis.toNativeMillis(10_000),
                                timeout?.socketTimeoutMillis.toNativeMillis(30_000),
                                continuation,
                            )
                        }
                    }
                    val activeCall = checkNotNull(call)
                    call = null
                    return NativeResponse(head, activeCall)
                } catch (failure: PixivEchFailure) {
                    if (policy == PixivTlsPolicy.ECH && failure.error == PixivEchError.REJECTED && configOverride == null) {
                        resolver.configCache.invalidate(ech)
                    }
                    throw failure
                } finally {
                    call?.close()
                }
            }

            try {
                return try {
                    send()
                } catch (failure: PixivEchFailure) {
                    if (policy != PixivTlsPolicy.ECH || failure.error != PixivEchError.REJECTED || configOverride != null) {
                        throw failure
                    }
                    // HTTP 尚未发送，重新查一次 ECH 配置后可安全重试。
                    send()
                }
            } catch (failure: PixivEchFailure) {
                val stage = when (failure.error) {
                    PixivEchError.REJECTED, PixivEchError.CERTIFICATE, PixivEchError.TLS_HANDSHAKE -> NetworkDiagnosticStage.TLS
                    PixivEchError.CONNECT_TIMEOUT -> NetworkDiagnosticStage.CONNECT
                    else -> null
                }
                stage?.let {
                    config.trace?.record(
                        NetworkDiagnosticEvent(
                            it, NetworkDiagnosticEventStatus.FAILED, host,
                            sni = NetworkDiagnosticSni.REJECTED.takeIf { failure.error == PixivEchError.REJECTED },
                        )
                    )
                }
                throw failure.asKtorFailure(host, timeout)
            }
        }

        fun NativeResponse.toHttpResponse(): HttpResponseData {
            recordHead(host, data.url.port, head)
            val responseBody = call.asChannel(context, host, timeout)
            return HttpResponseData(
                HttpStatusCode.fromValue(head.status),
                start,
                head.headers,
                head.version,
                responseBody,
                context,
            )
        }

        if (!isManagedImage) {
            return executeOnRoute(PixivTlsPolicy.ECH).toHttpResponse()
        }

        if (imageFallbackState.preferNoSni()) {
            return try {
                executeOnRoute(PixivTlsPolicy.NO_SNI).toHttpResponse()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // 冷却期内源站 No-SNI 也失败时清除冷却，下次重新探测 Cloudflare ECH。
                imageFallbackState.clearCooldown()
                throw failure
            }
        }

        var echFailure: Throwable? = null
        try {
            val attempt = executeOnRoute(PixivTlsPolicy.ECH)
            if (!shouldFallbackPixivImageStatus(attempt.head.status)) {
                imageFallbackState.recordEchSuccess()
                return attempt.toHttpResponse()
            }
            attempt.call.close()
            recordHead(host, data.url.port, attempt.head)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            echFailure = failure
        }

        return try {
            val fallback = executeOnRoute(PixivTlsPolicy.NO_SNI)
            if (!shouldFallbackPixivImageStatus(fallback.head.status)) {
                imageFallbackState.recordFallbackSuccess()
            }
            fallback.toHttpResponse()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (fallbackFailure: Exception) {
            echFailure?.let(fallbackFailure::addSuppressed)
            throw fallbackFailure
        }
    }

    private fun getOrCreateNoSniTransport(): PixivEchTransport {
        transportLock.lock()
        try {
            if (closed) throw CancellationException("ECH engine closed")
            return noSniNative ?: createPixivEchTransport().also { noSniNative = it }
        } finally {
            transportLock.unlock()
        }
    }

    private fun recordHead(host: String, port: Int, head: NativeHead) {
        val trace = config.trace ?: return
        val routeMode = if (head.tlsPolicy == PixivTlsPolicy.ECH) {
            NetworkDiagnosticRouteMode.ECH
        } else {
            NetworkDiagnosticRouteMode.DIRECT
        }
        trace.record(
            NetworkDiagnosticEvent(
                NetworkDiagnosticStage.CONNECT, NetworkDiagnosticEventStatus.SUCCEEDED, host,
                route = NetworkDiagnosticRoute(routeMode, head.peerIp, port),
                reusedConnection = head.reused,
            )
        )
        trace.record(
            NetworkDiagnosticEvent(
                NetworkDiagnosticStage.TLS, NetworkDiagnosticEventStatus.SUCCEEDED, host,
                tlsVersion = when (head.tlsVersion) {
                    12 -> "TLSv1.2"
                    13 -> "TLSv1.3"
                    else -> null
                },
                sni = when (head.tlsPolicy) {
                    PixivTlsPolicy.ECH -> NetworkDiagnosticSni.ENCRYPTED
                    PixivTlsPolicy.NO_SNI -> NetworkDiagnosticSni.OMITTED
                    null -> null
                },
            )
        )
        trace.record(
            NetworkDiagnosticEvent(
                NetworkDiagnosticStage.HTTP, NetworkDiagnosticEventStatus.SUCCEEDED, host, httpStatus = head.status,
            )
        )
    }

    override fun close() {
        super.close()
        darwin.close()
        dns?.close()
        native?.close()
        val fallbackTransport = run {
            transportLock.lock()
            try {
                closed = true
                noSniNative.also { noSniNative = null }
            } finally {
                transportLock.unlock()
            }
        }
        fallbackTransport?.close()
    }

    private data class NativeResponse(
        val head: NativeHead,
        val call: NativeCall,
    )

    companion object : HttpClientEngineFactory<PixivEchEngineConfig> {
        override fun create(block: PixivEchEngineConfig.() -> Unit): PixivEchEngine =
            PixivEchEngine(PixivEchEngineConfig().apply(block))
    }
}

private fun NativeCall.asChannel(
    context: kotlin.coroutines.CoroutineContext,
    host: String,
    timeout: HttpTimeoutConfig?,
): ByteReadChannel {
    val writer = CoroutineScope(context).writer(Dispatchers.Default, autoFlush = true) {
        try {
            while (true) {
                val block = read()
                if (block.isEmpty()) break
                channel.writeFully(block)
            }
        } catch (failure: PixivEchFailure) {
            throw failure.asKtorFailure(host, timeout)
        }
    }
    writer.job.invokeOnCompletion { close() }
    return object : ByteReadChannel by writer.channel {
        override fun cancel(cause: Throwable?) {
            writer.channel.cancel(cause)
            writer.job.cancel()
        }
    }
}

private fun PixivEchFailure.asKtorFailure(host: String, timeout: HttpTimeoutConfig?): Throwable = when (error) {
    PixivEchError.CONNECT_TIMEOUT -> ConnectTimeoutException(
        "Connection to $host timed out (connect_timeout=${timeout?.connectTimeoutMillis} ms)", this,
    )
    PixivEchError.SOCKET_TIMEOUT -> SocketTimeoutException(
        "Socket for $host timed out (socket_timeout=${timeout?.socketTimeoutMillis} ms)", this,
    )
    else -> this
}

private fun Long?.toNativeMillis(default: Long): ULong =
    if (this == HttpTimeoutConfig.INFINITE_TIMEOUT_MS) 0uL else (this ?: default).toULong()

private suspend fun OutgoingContent.buffered(): ByteArray = when (this) {
    is OutgoingContent.NoContent -> byteArrayOf()
    is OutgoingContent.ByteArrayContent -> bytes()
    is OutgoingContent.ReadChannelContent -> readFrom().readBuffer().readByteArray()
    is OutgoingContent.WriteChannelContent -> coroutineScope {
        val channel = ByteChannel(autoFlush = true)
        launch {
            try {
                writeTo(channel)
                channel.flushAndClose()
            } catch (failure: Throwable) {
                channel.cancel(failure)
                throw failure
            }
        }
        channel.readBuffer().readByteArray()
    }
    is OutgoingContent.ContentWrapper -> delegate().buffered()
    is OutgoingContent.ProtocolUpgrade -> throw IOException("Pixiv TLS routes do not support protocol upgrades")
}
