package com.mrl.pixiv.common.network

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting.ECH
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Dns
import okhttp3.EventListener
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.conscrypt.EchRejectedException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

fun OkHttpClient.Builder.bypassECH(
    queryUrl: String,
    dohClient: OkHttpClient = OkHttpClient(),
): OkHttpClient.Builder = bypassECH(queryUrl, dohClient, null)

internal fun OkHttpClient.Builder.bypassECH(
    queryUrl: String,
    dohClient: OkHttpClient,
    observeDns: ((List<NetworkDiagnosticResolver>) -> Unit)?,
): OkHttpClient.Builder {
    val dohResolver = DnsJsonResolver(queryUrl, baseClient = dohClient)
    val originResolver = RacingOriginDnsResolver(
        timeoutSeconds = DOH_TIMEOUT_SECONDS,
        dohLookup = dohResolver::lookup,
        systemLookup = Dns.SYSTEM::lookup,
    )
    val echBootstrapResolver = DnsJsonResolver(ECH.DEFAULT_DOH_URL, baseClient = dohClient)
    val echConfig = PixivEchConfigCache(
        lookup = {
            try {
                dohResolver.lookupEchConfig()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (queryUrl == ECH.DEFAULT_DOH_URL) {
                    throw failure
                }
                // 自定义解析器不支持 HTTPS 记录时，使用内置解析器并严格验证证书。
                Logger.w(failure) { "Configured DoH could not resolve ECH; trying bootstrap resolver" }
                echBootstrapResolver.lookupEchConfig()
            }
        },
    )
    val activeCall = ThreadLocal<Call>()
    return dns(
        PixivEchDns(
            originLookup = originResolver::lookup,
            observeDns = observeDns,
        )
    ).proxy(
        null
    ).proxySelector(
        PixivEchProxySelector
    ).sslSocketFactory(
        PixivEchSslSocketFactory(PixivEchTls.socketFactory) { socket ->
            PixivEchTls.configure(socket, fetchEchConfigForCall(socket, activeCall, echConfig))
        },
        PixivEchTls.trustManager,
    ).addInterceptor { chain ->
        val call = chain.call()
        val previous = activeCall.get()
        activeCall.set(call)
        try {
            try {
                chain.proceed(chain.request())
            } catch (failure: EchRejectedException) {
                if (call.isCanceled()) throw failure
                // 握手被拒时 HTTP 请求尚未发送；密钥轮换后重新查询一次，禁止明文回退。
                runBlocking { echConfig.invalidate() }
                chain.proceed(chain.request())
            }
        } finally {
            if (previous == null) activeCall.remove() else activeCall.set(previous)
        }
    }
}

internal fun fetchEchConfigForCall(
    sslSocket: SSLSocket,
    activeCall: ThreadLocal<Call>,
    echConfig: PixivEchConfigCache,
): ByteArray {
    val call = activeCall.get()
    if (call?.isCanceled() == true || sslSocket.isClosed) {
        throw IOException("Canceled")
    }
    return try {
        runBlocking {
            val job = coroutineContext.job
            call?.addEventListener(object : EventListener() {
                override fun canceled(call: Call) {
                    job.cancel(CancellationException("Call canceled"))
                }
            })
            if (call?.isCanceled() == true || sslSocket.isClosed) {
                throw IOException("Canceled")
            }
            echConfig.get()
        }
    } catch (cancelled: CancellationException) {
        throw IOException("Canceled", cancelled)
    }
}

/**
 * ECH 模式下的按域名代理选择器：Pixiv 托管域名强制直连走 ECH，
 * 自定义反代或图源等其他域名遵循系统代理设置。
 */
internal object PixivEchProxySelector : ProxySelector() {
    override fun select(uri: URI): List<Proxy> {
        val host = uri.host?.lowercase()?.removeSuffix(".")
        if (host != null && host in PIXIV_BYPASS_HOSTS) {
            return listOf(Proxy.NO_PROXY)
        }
        return SystemProxySelector.select(uri)
    }

    override fun connectFailed(uri: URI, address: SocketAddress, exception: IOException) {
        val host = uri.host?.lowercase()?.removeSuffix(".")
        if (host == null || host !in PIXIV_BYPASS_HOSTS) {
            SystemProxySelector.connectFailed(uri, address, exception)
        }
    }
}

internal class PixivEchDns(
    private val originLookup: (String) -> DnsLookupResult?,
    private val fallback: Map<String, String> = PIXIV_ECH_FALLBACKS,
    private val aliases: Map<String, String> = PIXIV_DNS_ALIASES,
    private val managedHosts: Set<String> = PIXIV_BYPASS_HOSTS,
    private val systemDns: Dns = Dns.SYSTEM,
    private val fallbackLookup: (String) -> List<InetAddress> = ::parseFallbackAddresses,
    private val observeDns: ((List<NetworkDiagnosticResolver>) -> Unit)? = null,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val normalizedHostname = hostname.lowercase().removeSuffix(".")
        val fallbackHost = fallback.entries
            .firstOrNull { [host] -> host.equals(normalizedHostname, ignoreCase = true) }
            ?.value
        val isManagedHost = normalizedHostname in managedHosts || fallbackHost != null
        if (!isManagedHost) {
            return systemDns.lookup(hostname).logResult(hostname, "system DNS").also {
                observeDns?.invoke(listOf(NetworkDiagnosticResolver.SYSTEM))
            }
        }

        val originHostname = aliases[normalizedHostname] ?: hostname
        val originResult = lookupResultSafely("origin DNS", hostname) {
            originLookup(originHostname)
        }
        val fallbackAddresses = fallbackHost?.let {
            lookupSafely("fallback", hostname) {
                fallbackLookup(it)
            }
        }.orEmpty()
        val bypassAddresses = (originResult?.addresses.orEmpty() + fallbackAddresses).distinct()
        if (bypassAddresses.isNotEmpty()) {
            observeDns?.invoke(buildList {
                originResult?.resolver?.let(::add)
                if (fallbackAddresses.isNotEmpty()) add(NetworkDiagnosticResolver.FALLBACK)
            })
            val source = when {
                originResult != null && fallbackAddresses.isNotEmpty() ->
                    "${originResult.source} + fallback"
                originResult != null -> originResult.source
                else -> "fallback"
            }
            return bypassAddresses.logResult(hostname, source)
        }

        throw UnknownHostException("No bypass addresses found for $hostname")
    }

    private fun lookupSafely(
        source: String,
        hostname: String,
        block: () -> List<InetAddress>,
    ): List<InetAddress> = try {
        block()
    } catch (e: Exception) {
        Logger.w(e) { "$source lookup failed for $hostname" }
        emptyList()
    }

    private fun lookupResultSafely(
        source: String,
        hostname: String,
        block: () -> DnsLookupResult?,
    ): DnsLookupResult? = try {
        block()
    } catch (e: Exception) {
        if (Thread.currentThread().isInterrupted) {
            throw e
        }
        Logger.w(e) { "$source lookup failed for $hostname" }
        null
    }

    private fun List<InetAddress>.logResult(
        hostname: String,
        source: String,
    ): List<InetAddress> = distinct().also {
        Logger.d { "DNS lookup $hostname via $source returned ${it.size} addresses" }
    }
}

internal data class DnsLookupResult(
    val source: String,
    val addresses: List<InetAddress>,
    val resolver: NetworkDiagnosticResolver? = null,
)

internal class RacingOriginDnsResolver(
    timeoutSeconds: Int,
    private val dohLookup: (String) -> List<InetAddress>,
    private val systemLookup: (String) -> List<InetAddress>,
    private val executor: ExecutorService = OriginDnsExecutor.instance,
) {
    private val timeoutSeconds = timeoutSeconds.coerceAtLeast(MIN_DOH_TIMEOUT_SECONDS)

    fun lookup(hostname: String): DnsLookupResult? {
        val tasks = listOf(
            addressLookupTask("DoH($hostname)", NetworkDiagnosticResolver.DOH) {
                dohLookup(hostname)
            },
            addressLookupTask("system origin DNS($hostname)", NetworkDiagnosticResolver.SYSTEM) {
                systemLookup(hostname)
            },
        )
        return try {
            executor.invokeAny(
                tasks,
                timeoutSeconds.toLong(),
                TimeUnit.SECONDS,
            )
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw UnknownHostException("Origin DNS lookup interrupted for $hostname").apply {
                initCause(e)
            }
        } catch (e: TimeoutException) {
            Logger.w(e) { "Origin DNS lookup timed out for $hostname" }
            null
        } catch (e: ExecutionException) {
            Logger.w(e.cause ?: e) { "All origin DNS lookups failed for $hostname" }
            null
        }
    }

    private fun addressLookupTask(
        source: String,
        resolver: NetworkDiagnosticResolver,
        lookup: () -> List<InetAddress>,
    ) = Callable {
        try {
            val addresses = lookup().distinct()
            if (addresses.isEmpty()) {
                throw UnknownHostException("$source returned no addresses")
            }
            DnsLookupResult(source, addresses, resolver)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw e
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: Exception) {
            Logger.w(e) { "$source lookup failed" }
            throw e
        }
    }
}

internal class DnsJsonResolver(
    private val queryUrl: String,
    private val timeoutSeconds: Int = DOH_TIMEOUT_SECONDS,
    baseClient: OkHttpClient = OkHttpClient(),
) {
    private val endpoint by lazy {
        queryUrl.toHttpUrl().also {
            if (!it.isHttps) throw IOException("DoH endpoint must use HTTPS")
        }
    }
    private val client by lazy {
        baseClient.newBuilder().apply {
            // ECH 的 DNS 查询也必须直连，避免继承桌面端启用的系统代理。
            proxy(Proxy.NO_PROXY)
            socketFactory(DirectSocketFactory)
            followSslRedirects(false)
            callTimeout(
                timeoutSeconds.coerceAtLeast(MIN_DOH_TIMEOUT_SECONDS)
                    .seconds
                    .toJavaDuration()
            )
        }.build()
    }

    fun lookup(hostname: String): List<InetAddress> =
        decodeDnsJsonAddresses(query(hostname, "A"))

    suspend fun lookupEchConfig(): PixivEchConfig =
        decodePixivEchConfig(queryCancellable(PIXIV_ECH_CONFIG_HOST, "HTTPS"))

    private fun newQueryCall(hostname: String, type: String): Call {
        val url = endpoint.newBuilder()
            .setQueryParameter("name", hostname)
            .setQueryParameter("type", type)
            .build()
        return client.newCall(
            Request.Builder()
                .url(url)
                .header("Accept", "application/dns-json")
                .build()
        )
    }

    private fun query(hostname: String, type: String): String =
        executeQueryCall(newQueryCall(hostname, type))

    private suspend fun queryCancellable(hostname: String, type: String): String =
        suspendCancellableCoroutine { continuation ->
            val call = newQueryCall(hostname, type)
            continuation.invokeOnCancellation { call.cancel() }
            if (!continuation.isActive) return@suspendCancellableCoroutine
            Dispatchers.IO.dispatch(EmptyCoroutineContext) {
                val result = runCatching { executeQueryCall(call) }
                if (continuation.isActive) {
                    continuation.resumeWith(result)
                }
            }
        }

    private fun executeQueryCall(call: Call): String =
        call.execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("DoH request failed with HTTP ${response.code}")
            }
            response.body.string()
        }
}

internal fun decodeDnsJsonAddresses(body: String): List<InetAddress> = try {
    decodePixivDnsAddresses(body).value.mapNotNull(::parseIpv4Address)
} catch (failure: PixivDnsStatusException) {
    throw UnknownHostException(failure.message)
}

internal fun parseIpv4Address(value: String): InetAddress? =
    parseIpv4Bytes(value)?.let(InetAddress::getByAddress)

internal fun parseFallbackAddresses(value: String): List<InetAddress> =
    value.split(FALLBACK_ADDRESS_SEPARATOR)
        .mapNotNull(::parseIpv4Address)
        .distinct()

internal class PixivEchSslSocketFactory(
    private val delegate: SSLSocketFactory,
    private val echHosts: Set<String> = PIXIV_ECH_HOSTS,
    private val configureEchTls: (SSLSocket) -> Unit,
) : SSLSocketFactory() {
    override fun getDefaultCipherSuites(): Array<String> =
        delegate.defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> =
        delegate.supportedCipherSuites

    override fun createSocket(): Socket =
        delegate.createSocket()

    override fun createSocket(
        socket: Socket?,
        host: String?,
        port: Int,
        autoClose: Boolean,
    ): Socket {
        val rawSocket = socket ?: throw SocketException("Socket is null")
        val peerAddress = rawSocket.inetAddress
            ?: throw SocketException("Socket is not connected")
        return delegate.createSocket(
            rawSocket,
            host ?: peerAddress.hostAddress,
            port,
            autoClose,
        ).configureServerName(host)
    }

    override fun createSocket(host: String?, port: Int): Socket =
        delegate.createSocket(requireHost(host), port).configureServerName(host)

    override fun createSocket(
        host: String?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int,
    ): Socket = delegate.createSocket(
        requireHost(host),
        port,
        localAddress,
        localPort,
    ).configureServerName(host)

    override fun createSocket(address: InetAddress?, port: Int): Socket =
        delegate.createSocket(address, port)

    override fun createSocket(
        address: InetAddress?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int,
    ): Socket = delegate.createSocket(
        address,
        port,
        localAddress,
        localPort,
    )

    private fun requireHost(host: String?): String =
        host ?: throw UnknownHostException("Host is null")

    private fun Socket.configureServerName(host: String?): Socket {
        val sslSocket = this as? SSLSocket
            ?: throwAndClose(SocketException("Delegate did not create an SSLSocket"))
        return try {
            if (host?.lowercase()?.removeSuffix(".") in echHosts) {
                // 保留真实的内层域名，使用 ECH 加密 ClientHello，HTTP Host 与证书校验均不变。
                configureEchTls(sslSocket)
            }
            sslSocket
        } catch (failure: Throwable) {
            throwAndClose(failure)
        }
    }

    private fun Socket.throwAndClose(failure: Throwable): Nothing {
        try {
            close()
        } catch (closeFailure: Throwable) {
            failure.addSuppressed(closeFailure)
        }
        throw failure
    }
}

private object OriginDnsExecutor {
    val instance: ExecutorService = Executors.newFixedThreadPool(MAX_ORIGIN_DNS_THREADS) { task ->
        Thread(task, "PiPixiv-origin-dns").apply {
            isDaemon = true
        }
    }
}

private const val MIN_DOH_TIMEOUT_SECONDS = 1
private const val MAX_ORIGIN_DNS_THREADS = 8
