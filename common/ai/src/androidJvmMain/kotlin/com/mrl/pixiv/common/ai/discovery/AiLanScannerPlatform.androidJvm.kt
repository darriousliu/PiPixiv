package com.mrl.pixiv.common.ai.discovery

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.Socket
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

private const val DEFAULT_NIO_BATCH_SIZE = 128
private const val OKHTTP_CONNECT_TIMEOUT_MS = 500L
private const val OKHTTP_IO_TIMEOUT_MS = 1_000L
private const val OKHTTP_CALL_TIMEOUT_MS = 1_200L

/** 通过 JDK [NetworkInterface] 枚举活跃私有 IPv4 子网（桌面端默认路径，Android 兜底路径）。 */
internal suspend fun discoverSubnetsViaNetworkInterfaces(): List<LocalIpv4Subnet> =
    withContext(Dispatchers.IO) {
        val result = mutableListOf<LocalIpv4Subnet>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull()
            ?: return@withContext emptyList()
        while (interfaces.hasMoreElements()) {
            val iface = interfaces.nextElement()
            val isUsable = runCatching {
                iface.isUp && !iface.isLoopback && !iface.isVirtual && !iface.isPointToPoint
            }.getOrDefault(false)
            if (!isUsable) continue
            val name = iface.name.orEmpty()
            if (isExcludedInterfaceName(name)) continue

            for (ifaceAddr in iface.interfaceAddresses) {
                val addr = ifaceAddr.address as? Inet4Address ?: continue
                val bytes = addr.address
                if (bytes.size != 4) continue
                val ipv4 = ipv4FromBytes(
                    bytes[0].toInt(),
                    bytes[1].toInt(),
                    bytes[2].toInt(),
                    bytes[3].toInt(),
                )
                if (!isPrivateLanIpv4(ipv4)) continue
                val prefix = ifaceAddr.networkPrefixLength.toInt().coerceIn(8, 30)
                result.add(
                    LocalIpv4Subnet(
                        interfaceName = name,
                        localAddress = ipv4,
                        prefixLength = prefix,
                    )
                )
            }
        }
        result
    }

/** 创建无重试、短超时、直连的 OkHttp 探测客户端；传入 [socketFactory] 时绑定指定物理局域网网卡。 */
internal fun createOkHttpProbeClient(
    socketFactory: SocketFactory? = null,
): HttpClient = HttpClient(OkHttp) {
    followRedirects = false
    engine {
        config {
            connectionPool(ConnectionPool(16, 5, TimeUnit.SECONDS))
            dispatcher(
                Dispatcher().apply {
                    maxRequests = 32
                    maxRequestsPerHost = 4
                }
            )
            proxy(Proxy.NO_PROXY)
            dns(NumericIpv4FirstDns)
            socketFactory(socketFactory ?: DirectProbeSocketFactory)
            connectTimeout(OKHTTP_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            readTimeout(OKHTTP_IO_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            writeTimeout(OKHTTP_IO_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            callTimeout(OKHTTP_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            retryOnConnectionFailure(false)
            followRedirects(false)
            followSslRedirects(false)
        }
    }
}

/** 用非阻塞 NIO [Selector] 分批探测开放 TCP 端口，使用原始字节 IP 构造地址以避免 DNS 查询。 */
internal suspend fun probeOpenTcpPortsWithSelector(
    targets: List<TcpProbeTarget>,
    timeoutMillis: Int,
    batchSize: Int = DEFAULT_NIO_BATCH_SIZE,
): List<TcpProbeTarget> = withContext(Dispatchers.IO) {
    if (targets.isEmpty()) return@withContext emptyList()
    val openTargets = mutableListOf<TcpProbeTarget>()
    val context = currentCoroutineContext()

    for (batch in targets.chunked(batchSize.coerceAtLeast(16))) {
        context.ensureActive()
        openTargets += probeBatchWithSelector(batch, timeoutMillis)
    }
    openTargets
}

private suspend fun probeBatchWithSelector(
    batch: List<TcpProbeTarget>,
    timeoutMillis: Int,
): List<TcpProbeTarget> {
    val openTargets = mutableListOf<TcpProbeTarget>()
    val channels = mutableListOf<SocketChannel>()
    val selector = runCatching { Selector.open() }.getOrNull() ?: return emptyList()
    val context = currentCoroutineContext()

    try {
        var pendingCount = 0
        for (target in batch) {
            context.ensureActive()
            val socketAddr = toNumericSocketAddress(target) ?: continue
            val channel = runCatching { SocketChannel.open() }.getOrNull() ?: continue
            var registered = false
            try {
                channel.configureBlocking(false)
                val connectedImmediately = channel.connect(socketAddr)
                if (connectedImmediately) {
                    openTargets += target
                    closeQuietly(channel)
                } else {
                    channel.register(selector, SelectionKey.OP_CONNECT, target)
                    channels += channel
                    pendingCount += 1
                    registered = true
                }
            } catch (_: Throwable) {
                if (!registered) {
                    closeQuietly(channel)
                }
            }
        }

        val deadlineNanos = System.nanoTime() + timeoutMillis.coerceAtLeast(50) * 1_000_000L
        while (pendingCount > 0) {
            context.ensureActive()
            val remainingMillis = (deadlineNanos - System.nanoTime()) / 1_000_000L
            if (remainingMillis <= 0L) break

            val readyCount = runCatching { selector.select(remainingMillis.coerceAtMost(80L)) }
                .getOrDefault(0)
            if (readyCount <= 0) continue

            val iterator = selector.selectedKeys().iterator()
            while (iterator.hasNext()) {
                val key = iterator.next()
                iterator.remove()
                val channel = key.channel() as? SocketChannel ?: continue
                val target = key.attachment() as? TcpProbeTarget
                val connected = runCatching { key.isValid && key.isConnectable && channel.finishConnect() }
                    .getOrDefault(false)
                if (connected && target != null) {
                    openTargets += target
                }
                pendingCount -= 1
                try {
                    key.cancel()
                } catch (_: Throwable) {
                }
                closeQuietly(channel)
            }
        }
    } finally {
        channels.forEach(::closeQuietly)
        closeQuietly(selector)
    }
    return openTargets
}

/** 构造纯数字 IP 的 [InetAddress]，不触发任何域名解析。 */
internal fun toNumericInetAddress(host: String): InetAddress? {
    val bytes = parseIpv4Bytes(host) ?: return null
    return runCatching { InetAddress.getByAddress(host, bytes) }.getOrNull()
}

/** 构造纯数字 IP 的 [InetSocketAddress]，不触发任何域名解析。 */
internal fun toNumericSocketAddress(target: TcpProbeTarget): InetSocketAddress? {
    val inetAddr = toNumericInetAddress(target.host) ?: return null
    return InetSocketAddress(inetAddr, target.port)
}

internal fun closeQuietly(closeable: AutoCloseable) {
    try {
        closeable.close()
    } catch (_: Throwable) {
    }
}

private object NumericIpv4FirstDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val ipv4Bytes = parseIpv4Bytes(hostname)
        if (ipv4Bytes != null) {
            runCatching { InetAddress.getByAddress(hostname, ipv4Bytes) }.getOrNull()?.let {
                return listOf(it)
            }
        }
        return Dns.SYSTEM.lookup(hostname)
    }
}

private object DirectProbeSocketFactory : SocketFactory() {
    override fun createSocket(): Socket = Socket(Proxy.NO_PROXY)

    override fun createSocket(host: String, port: Int): Socket =
        createSocket().apply { connect(InetSocketAddress(host, port)) }

    override fun createSocket(address: InetAddress, port: Int): Socket =
        createSocket().apply { connect(InetSocketAddress(address, port)) }

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        createSocket().apply {
            bind(InetSocketAddress(localHost, localPort))
            connect(InetSocketAddress(host, port))
        }

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        createSocket().apply {
            bind(InetSocketAddress(localAddress, localPort))
            connect(InetSocketAddress(address, port))
        }
}
