package com.mrl.pixiv.common.ai.discovery

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import com.mrl.pixiv.common.util.AppUtil
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileDescriptor
import java.net.Inet4Address
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.resume

private const val ANDROID_POLL_BATCH_SIZE = 85
private const val ANDROID_FALLBACK_SOCKET_CONCURRENCY = 64
private const val ANDROID_PER_PORT_TCP_BUDGET_MS = 2_500L

private data class AndroidLanBinding(
    val network: Network,
    val subnets: List<LocalIpv4Subnet>,
)

internal actual suspend fun openLanScanSession(
    includeSubnets: Boolean,
): AiLanScanPlatformSession {
    val binding = if (includeSubnets) {
        withContext(Dispatchers.IO) { findActivePhysicalLanNetwork() }
    } else {
        null
    }
    val subnets = when {
        !includeSubnets -> emptyList()
        binding != null -> binding.subnets
        else -> discoverSubnetsViaNetworkInterfaces()
    }
    val probeClient = createOkHttpProbeClient(socketFactory = binding?.network?.socketFactory)
    return AndroidLanScanSession(
        lanNetwork = binding?.network,
        subnets = subnets,
        httpClient = probeClient,
    )
}

private class AndroidLanScanSession(
    private val lanNetwork: Network?,
    override val subnets: List<LocalIpv4Subnet>,
    override val httpClient: HttpClient,
) : AiLanScanPlatformSession {
    override val maxScanSubnets: Int = 1
    override val portScanConcurrency: Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || lanNetwork == null) 3 else 2

    @OptIn(ExperimentalCoroutinesApi::class)
    private val fallbackProbeDispatcher by lazy {
        Dispatchers.IO.limitedParallelism(ANDROID_FALLBACK_SOCKET_CONCURRENCY)
    }

    override suspend fun probeOpenTcpPorts(
        targets: List<TcpProbeTarget>,
        timeoutMillis: Int,
    ): List<TcpProbeTarget> {
        if (targets.isEmpty()) return emptyList()
        val network = lanNetwork
            ?: return probeOpenTcpPortsWithSelector(targets, timeoutMillis, batchSize = ANDROID_POLL_BATCH_SIZE)

        val effectiveTimeout = timeoutMillis.coerceIn(100, 240)
        // Android 10+ 优先走非阻塞 Os.poll + Network.bindSocket(fd)，兼顾绕过 VPN TUN 与高并发多端口扫描。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pollResult = probeWithAndroidPoll(network, targets, effectiveTimeout)
            if (pollResult != null) return pollResult
        }

        return probeWithNetworkSockets(network, targets, effectiveTimeout)
    }

    private suspend fun probeWithNetworkSockets(
        network: Network,
        targets: List<TcpProbeTarget>,
        timeoutMillis: Int,
    ): List<TcpProbeTarget> {
        val openTargets = ConcurrentLinkedQueue<TcpProbeTarget>()
        withTimeoutOrNull(ANDROID_PER_PORT_TCP_BUDGET_MS) {
            coroutineScope {
                targets.map { target ->
                    async(fallbackProbeDispatcher) {
                        if (connectViaNetworkSocket(network, target, timeoutMillis)) {
                            openTargets.add(target)
                        }
                    }
                }.awaitAll()
            }
        }
        return openTargets.toList()
    }

    override fun close() {
        httpClient.close()
    }
}

/**
 * 使用非阻塞 [Os.socket] + [Network.bindSocket] + [Os.poll] 分批探测开放端口。
 *
 * 单个端口仅占用 1 条 IO 线程即可并发复用 85 个物理网卡 FD，多端口并发时既绕过 VPN TUN，
 * 又显著减少阻塞线程与总等待轮次；若首批无法建立任何非阻塞 FD，返回 null 交由上层回退到 SocketFactory。
 */
private suspend fun probeWithAndroidPoll(
    network: Network,
    targets: List<TcpProbeTarget>,
    timeoutMillis: Int,
): List<TcpProbeTarget>? = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
    val openTargets = mutableListOf<TcpProbeTarget>()
    val context = currentCoroutineContext()
    var isFirstBatch = true

    for (batch in targets.chunked(ANDROID_POLL_BATCH_SIZE)) {
        context.ensureActive()
        val batchOpen = probeBatchWithAndroidPoll(network, batch, timeoutMillis)
        if (batchOpen == null) {
            if (isFirstBatch) return@withContext null
            continue
        }
        isFirstBatch = false
        openTargets += batchOpen
    }
    openTargets
}

private suspend fun probeBatchWithAndroidPoll(
    network: Network,
    batch: List<TcpProbeTarget>,
    timeoutMillis: Int,
): List<TcpProbeTarget>? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val openTargets = mutableListOf<TcpProbeTarget>()
    val activePollFds = ArrayList<StructPollfd>(batch.size)
    val context = currentCoroutineContext()
    var createdAny = false

    try {
        for (target in batch) {
            context.ensureActive()
            val inetAddr = toNumericInetAddress(target.host) ?: continue
            val fd = try {
                Os.socket(
                    OsConstants.AF_INET,
                    OsConstants.SOCK_STREAM or OsConstants.SOCK_NONBLOCK,
                    0,
                )
            } catch (_: Throwable) {
                continue
            }
            try {
                network.bindSocket(fd)
            } catch (_: Throwable) {
                closeFdQuietly(fd)
                continue
            }
            createdAny = true

            try {
                Os.connect(fd, inetAddr, target.port)
                openTargets += target
                closeFdQuietly(fd)
            } catch (e: ErrnoException) {
                if (e.errno == OsConstants.EINPROGRESS) {
                    activePollFds.add(
                        StructPollfd().apply {
                            this.fd = fd
                            this.events = OsConstants.POLLOUT.toShort()
                            this.userData = target
                        }
                    )
                } else {
                    closeFdQuietly(fd)
                }
            } catch (_: Throwable) {
                closeFdQuietly(fd)
            }
        }

        if (!createdAny) return null

        val deadlineNanos = System.nanoTime() + timeoutMillis.coerceAtLeast(50) * 1_000_000L
        val errorMask = OsConstants.POLLERR or OsConstants.POLLHUP or OsConstants.POLLNVAL
        while (activePollFds.isNotEmpty()) {
            context.ensureActive()
            val remainingMs = ((deadlineNanos - System.nanoTime()) / 1_000_000L).toInt()
            if (remainingMs <= 0) break

            for (pfd in activePollFds) {
                pfd.revents = 0
            }
            val pollArray = activePollFds.toTypedArray()
            val ready = try {
                Os.poll(pollArray, remainingMs.coerceAtMost(80))
            } catch (e: ErrnoException) {
                if (e.errno == OsConstants.EINTR) continue else break
            } catch (_: Throwable) {
                break
            }
            if (ready <= 0) continue

            val iterator = activePollFds.iterator()
            while (iterator.hasNext()) {
                val pfd = iterator.next()
                val revents = pfd.revents.toInt()
                if (revents == 0) continue

                val fd = pfd.fd
                val target = pfd.userData as? TcpProbeTarget
                val hasError = (revents and errorMask) != 0
                if (!hasError && (revents and OsConstants.POLLOUT) != 0 && fd != null && target != null) {
                    val connected = try {
                        Os.getpeername(fd)
                        true
                    } catch (_: Throwable) {
                        false
                    }
                    if (connected) {
                        openTargets += target
                    }
                }
                if (fd != null) {
                    closeFdQuietly(fd)
                }
                iterator.remove()
            }
        }
    } finally {
        for (pfd in activePollFds) {
            pfd.fd?.let(::closeFdQuietly)
        }
        activePollFds.clear()
    }
    return openTargets
}

private suspend fun connectViaNetworkSocket(
    network: Network,
    target: TcpProbeTarget,
    timeoutMillis: Int,
): Boolean {
    val socketAddr = toNumericSocketAddress(target) ?: return false
    val socket = runCatching { network.socketFactory.createSocket() }.getOrNull() ?: return false
    return suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { closeQuietly(socket) }
        val connected = try {
            socket.connect(socketAddr, timeoutMillis)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        } finally {
            closeQuietly(socket)
        }
        if (continuation.isActive) {
            continuation.resume(connected)
        }
    }
}

private fun closeFdQuietly(fd: FileDescriptor) {
    try {
        Os.close(fd)
    } catch (_: Throwable) {
    }
}

/**
 * 通过 [ConnectivityManager] 查找活跃的非 VPN 物理 Wi-Fi / 以太网网络及其私有 IPv4 子网。
 *
 * 直接取物理网卡的 LinkProperties 与 Network 句柄，可同时规避蜂窝 NAT64 接口污染与 VPN TUN 假握手。
 */
private fun findActivePhysicalLanNetwork(): AndroidLanBinding? {
    val cm = runCatching {
        AppUtil.appContext.getSystemService(ConnectivityManager::class.java)
    }.getOrNull() ?: return null

    val candidates = mutableListOf<Pair<Int, AndroidLanBinding>>()
    val networks = buildSet {
        runCatching { cm.activeNetwork }.getOrNull()?.let(::add)
        @Suppress("DEPRECATION")
        runCatching { cm.allNetworks }.getOrNull()?.forEach(::add)
    }
    for (network in networks) {
        val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull() ?: continue
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
        val priority = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 0
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 1
            else -> continue
        }
        val linkProps = runCatching { cm.getLinkProperties(network) }.getOrNull() ?: continue
        val ifaceName = linkProps.interfaceName.orEmpty().ifEmpty {
            if (priority == 0) "wlan0" else "eth0"
        }
        val subnets = linkProps.linkAddresses.mapNotNull { linkAddress ->
            val addr = linkAddress.address as? Inet4Address ?: return@mapNotNull null
            val bytes = addr.address
            if (bytes.size != 4) return@mapNotNull null
            val ipv4 = ipv4FromBytes(
                bytes[0].toInt(),
                bytes[1].toInt(),
                bytes[2].toInt(),
                bytes[3].toInt(),
            )
            if (!isPrivateLanIpv4(ipv4)) return@mapNotNull null
            LocalIpv4Subnet(
                interfaceName = ifaceName,
                localAddress = ipv4,
                prefixLength = linkAddress.prefixLength.coerceIn(8, 30),
            )
        }
        if (subnets.isNotEmpty()) {
            candidates += priority to AndroidLanBinding(network = network, subnets = subnets)
        }
    }
    return candidates.minByOrNull { it.first }?.second
}
