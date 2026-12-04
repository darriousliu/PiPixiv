@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.mrl.pixiv.common.network

import cnames.structs.PixivEchCall
import cnames.structs.PixivEchClient
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_CANCELLED
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_CERTIFICATE
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_CONNECT_TIMEOUT
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_NO_SNI
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_OK
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_REJECTED
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_REQUIRED
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_SOCKET_TIMEOUT
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_TLS_HANDSHAKE
import com.mrl.pixiv.common.network.ech.PixivEchHead
import com.mrl.pixiv.common.network.ech.PixivEchRequest
import com.mrl.pixiv.common.network.ech.pixiv_ech_call_free
import com.mrl.pixiv.common.network.ech.pixiv_ech_client_free
import com.mrl.pixiv.common.network.ech.pixiv_ech_client_new
import com.mrl.pixiv.common.network.ech.pixiv_ech_read
import com.mrl.pixiv.common.network.ech.pixiv_ech_set_route
import com.mrl.pixiv.common.network.ech.pixiv_ech_start
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HeadersBuilder
import io.ktor.http.HttpProtocolVersion
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSLock

internal actual fun createPixivEchTransport(): PixivEchTransport = PixivEchNative()

private class PixivEchNative : PixivEchTransport {
    private val lock = NSLock()
    private var client = pixiv_ech_client_new()

    override fun close() {
        lock.lock()
        try {
            client?.let(::pixiv_ech_client_free)
            client = null
        } finally {
            lock.unlock()
        }
    }

    override fun start(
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
    ): NativeCall {
        val nativePolicy = when (policy) {
            PixivTlsPolicy.ECH -> PIXIV_ECH_REQUIRED
            PixivTlsPolicy.NO_SNI -> PIXIV_ECH_NO_SNI
        }
        lock.lock()
        try {
            val client = client ?: throw CancellationException("ECH engine closed")
            val result = memScoped {
                ech.withPointer { pointer ->
                    checkStatus(pixiv_ech_set_route(client, host, ips.joinToString(","), nativePolicy, pointer, ech.size.toULong()))
                }
                val authority = if (request.url.port == 443) host else "$host:${request.url.port}"
                val path = request.url.encodedPathAndQuery.let { if (it.startsWith('/')) it else "/$it" }
                val native = alloc<PixivEchRequest>()
                native.method = request.method.value.cstr.ptr
                native.url = "https://$authority$path".cstr.ptr
                native.headers = headers.cstr.ptr
                native.body_len = body.size.toULong()
                native.connect_timeout_ms = connectTimeoutMs
                native.socket_timeout_ms = socketTimeoutMs

                body.withPointer { pointer ->
                    native.body = pointer
                    val reference = StableRef.create(continuation)
                    pixiv_ech_start(client, native.ptr, reference.asCPointer(), staticCFunction(::completeHead))
                        ?: run {
                            reference.dispose()
                            throw PixivEchFailure(PixivEchError.OTHER)
                        }
                }
            }
            return PixivEchNativeCall(result)
        } finally {
            lock.unlock()
        }
    }
}

private class PixivEchNativeCall(private val handle: CPointer<PixivEchCall>) : NativeCall {
    override fun close() = pixiv_ech_call_free(handle)

    override suspend fun read(): ByteArray = suspendCancellableCoroutine { continuation ->
        val reference = StableRef.create(continuation)
        val status = pixiv_ech_read(handle, reference.asCPointer(), staticCFunction(::completeRead))
        if (status != PIXIV_ECH_OK) {
            reference.dispose()
            continuation.resumeWith(Result.failure(PixivEchFailure(status.toEchError())))
        }
    }
}

private fun checkStatus(code: Int) {
    when (code) {
        PIXIV_ECH_OK -> Unit
        PIXIV_ECH_CANCELLED -> throw CancellationException("Native request cancelled")
        else -> throw PixivEchFailure(code.toEchError())
    }
}

private fun Int.toEchError(): PixivEchError = when (this) {
    PIXIV_ECH_REJECTED -> PixivEchError.REJECTED
    PIXIV_ECH_CERTIFICATE -> PixivEchError.CERTIFICATE
    PIXIV_ECH_CONNECT_TIMEOUT -> PixivEchError.CONNECT_TIMEOUT
    PIXIV_ECH_SOCKET_TIMEOUT -> PixivEchError.SOCKET_TIMEOUT
    PIXIV_ECH_TLS_HANDSHAKE -> PixivEchError.TLS_HANDSHAKE
    else -> PixivEchError.OTHER
}

private fun completeHead(context: COpaquePointer?, code: Int, response: CPointer<PixivEchHead>?) {
    complete<NativeHead>(context) {
        checkStatus(code)
        val native = checkNotNull(response).pointed
        val headers = HeadersBuilder()
        // 保留 HTTP 头字段原始字节的 Latin-1 表示，并保留同名的多条字段。
        val bytes = native.headers.copyBytes(native.headers_len)
        val text = buildString(bytes.size) {
            for (byte in bytes) append((byte.toInt() and 0xff).toChar())
        }
        for (line in text.lineSequence().filter { it.isNotEmpty() }) {
            headers.append(line.substringBefore(':'), line.substringAfter(':'))
        }
        NativeHead(
            status = native.status.toInt(),
            headers = headers.build(),
            version = when (native.http_version.toInt()) {
                10 -> HttpProtocolVersion.HTTP_1_0
                11 -> HttpProtocolVersion.HTTP_1_1
                20 -> HttpProtocolVersion.HTTP_2_0
                else -> error("Unknown native HTTP version")
            },
            peerIp = native.peer_ip?.toKString(),
            tlsVersion = native.tls_version.toInt(),
            tlsPolicy = when (native.tls_policy) {
                PIXIV_ECH_REQUIRED -> PixivTlsPolicy.ECH
                PIXIV_ECH_NO_SNI -> PixivTlsPolicy.NO_SNI
                else -> null
            },
            reused = native.reused != 0.toUByte(),
        )
    }
}

private fun completeRead(context: COpaquePointer?, code: Int, data: CPointer<UByteVar>?, size: ULong) {
    complete<ByteArray>(context) {
        checkStatus(code)
        data.copyBytes(size)
    }
}

private inline fun <T> complete(context: COpaquePointer?, result: () -> T) {
    val reference = checkNotNull(context).asStableRef<CancellableContinuation<T>>()
    val continuation = reference.get()
    reference.dispose()
    if (continuation.isActive) continuation.resumeWith(runCatching(result))
}

private inline fun <T> ByteArray.withPointer(block: (CPointer<UByteVar>?) -> T): T =
    if (isEmpty()) block(null) else usePinned { block(it.addressOf(0).reinterpret()) }

private fun CPointer<UByteVar>?.copyBytes(size: ULong): ByteArray =
    if (size == 0uL) byteArrayOf() else checkNotNull(this).reinterpret<ByteVar>().readBytes(size.toInt())
