package com.mrl.pixiv.common.network

import io.ktor.client.request.HttpRequestData
import io.ktor.http.Headers
import io.ktor.http.HttpProtocolVersion
import kotlinx.coroutines.CancellableContinuation
import kotlinx.io.IOException

// Linux 和 Windows 上的 JVM、Android 构建也会编译 iosMain 元数据，但 Rust cinterop 只在 Mac 上生成，
// 所以 iosMain 只依赖这些 Kotlin 类型，绑定实现放在各 iOS 目标自己的源码目录中。
internal interface PixivEchTransport {
    fun start(
        request: HttpRequestData,
        host: String,
        ips: List<String>,
        policy: PixivTlsPolicy,
        ech: ByteArray,
        headers: String,
        body: ByteArray,
        connectTimeoutMs: ULong,
        socketTimeoutMs: ULong,
        continuation: CancellableContinuation<NativeHead>,
    ): NativeCall

    fun close()
}

internal interface NativeCall {
    suspend fun read(): ByteArray

    fun close()
}

internal expect fun createPixivEchTransport(): PixivEchTransport

internal enum class PixivTlsPolicy { ECH, NO_SNI }

internal enum class PixivEchError { REJECTED, CERTIFICATE, CONNECT_TIMEOUT, SOCKET_TIMEOUT, TLS_HANDSHAKE, OTHER }

internal data class NativeHead(
    val status: Int,
    val headers: Headers,
    val version: HttpProtocolVersion,
    val peerIp: String?,
    val tlsVersion: Int,
    val tlsPolicy: PixivTlsPolicy?,
    val reused: Boolean,
)

internal class PixivEchFailure(val error: PixivEchError) : IOException("Pixiv TLS transport failed ($error)")
