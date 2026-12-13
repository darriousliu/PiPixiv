@file:OptIn(ExperimentalForeignApi::class)

package com.mrl.pixiv.common.ai.discovery

import com.mrl.pixiv.common.data.setting.UserPreference
import com.mrl.pixiv.common.network.configureNetworkProxy
import com.mrl.pixiv.common.network.httpEngineFactory
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.darwin.inet_pton
import platform.posix.AF_INET
import platform.posix.EINPROGRESS
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.IFF_LOOPBACK
import platform.posix.IFF_POINTOPOINT
import platform.posix.IFF_UP
import platform.posix.O_NONBLOCK
import platform.posix.POLLERR
import platform.posix.POLLHUP
import platform.posix.POLLNVAL
import platform.posix.POLLOUT
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_ERROR
import platform.posix.close
import platform.posix.connect
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.getsockopt
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.sockaddr
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar
import kotlin.time.TimeSource

private const val POSIX_BATCH_SIZE = 85
private const val IOS_PROBE_CONNECT_TIMEOUT_MS = 600L
private const val IOS_PROBE_REQUEST_TIMEOUT_MS = 1_100L

internal actual suspend fun openLanScanSession(
    includeSubnets: Boolean,
): AiLanScanPlatformSession {
    val subnets = if (includeSubnets) discoverLocalIpv4SubnetsIos() else emptyList()
    val client = HttpClient(httpEngineFactory) {
        configureNetworkProxy(UserPreference.BypassSetting.Direct)
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = IOS_PROBE_CONNECT_TIMEOUT_MS
            requestTimeoutMillis = IOS_PROBE_REQUEST_TIMEOUT_MS
            socketTimeoutMillis = IOS_PROBE_REQUEST_TIMEOUT_MS
        }
    }
    return IosLanScanSession(
        subnets = subnets,
        httpClient = client,
    )
}

private class IosLanScanSession(
    override val subnets: List<LocalIpv4Subnet>,
    override val httpClient: HttpClient,
) : AiLanScanPlatformSession {
    override val maxScanSubnets: Int = 1
    override val portScanConcurrency: Int = 2

    override suspend fun probeOpenTcpPorts(
        targets: List<TcpProbeTarget>,
        timeoutMillis: Int,
    ): List<TcpProbeTarget> = withContext(Dispatchers.IO) {
        if (targets.isEmpty()) return@withContext emptyList()
        val openTargets = mutableListOf<TcpProbeTarget>()
        val context = currentCoroutineContext()

        for (batch in targets.chunked(POSIX_BATCH_SIZE)) {
            context.ensureActive()
            openTargets += probeBatchWithPoll(batch, timeoutMillis)
        }
        openTargets
    }

    override fun close() {
        httpClient.close()
    }
}

private suspend fun discoverLocalIpv4SubnetsIos(): List<LocalIpv4Subnet> =
    withContext(Dispatchers.IO) {
        val result = mutableListOf<LocalIpv4Subnet>()
        memScoped {
            val ifaddrsPtr = alloc<CPointerVar<ifaddrs>>()
            if (getifaddrs(ifaddrsPtr.ptr) != 0) return@memScoped
            try {
                var current = ifaddrsPtr.value
                while (current != null) {
                    val item = current.pointed
                    val flags = item.ifa_flags
                    val isUp = (flags and IFF_UP.toUInt()) != 0u
                    val isLoopback = (flags and IFF_LOOPBACK.toUInt()) != 0u
                    val isPointToPoint = (flags and IFF_POINTOPOINT.toUInt()) != 0u
                    val addrPtr = item.ifa_addr
                    val name = item.ifa_name?.toKString().orEmpty()

                    if (
                        isUp &&
                        !isLoopback &&
                        !isPointToPoint &&
                        !isExcludedInterfaceName(name) &&
                        addrPtr != null &&
                        addrPtr.pointed.sa_family.toInt() == AF_INET
                    ) {
                        val sin = addrPtr.reinterpret<sockaddr_in>().pointed
                        val addrBytes = sin.sin_addr.ptr.reinterpret<UByteVar>()
                        val ipv4 = ipv4FromBytes(
                            addrBytes[0].toInt(),
                            addrBytes[1].toInt(),
                            addrBytes[2].toInt(),
                            addrBytes[3].toInt(),
                        )
                        if (isPrivateLanIpv4(ipv4)) {
                            val maskPtr = item.ifa_netmask
                            val prefix = if (maskPtr != null && maskPtr.pointed.sa_family.toInt() == AF_INET) {
                                val maskBytes = maskPtr.reinterpret<sockaddr_in>().pointed.sin_addr.ptr.reinterpret<UByteVar>()
                                val maskInt = ipv4FromBytes(
                                    maskBytes[0].toInt(),
                                    maskBytes[1].toInt(),
                                    maskBytes[2].toInt(),
                                    maskBytes[3].toInt(),
                                )
                                maskInt.countOneBits().coerceIn(8, 30)
                            } else {
                                24
                            }
                            result.add(
                                LocalIpv4Subnet(
                                    interfaceName = name,
                                    localAddress = ipv4,
                                    prefixLength = prefix,
                                )
                            )
                        }
                    }
                    current = item.ifa_next
                }
            } finally {
                freeifaddrs(ifaddrsPtr.value)
            }
        }
        result
    }

private suspend fun probeBatchWithPoll(
    batch: List<TcpProbeTarget>,
    timeoutMillis: Int,
): List<TcpProbeTarget> {
    val openTargets = mutableListOf<TcpProbeTarget>()
    val pendingFds = IntArray(batch.size) { -1 }
    val pendingTargets = arrayOfNulls<TcpProbeTarget>(batch.size)
    var pendingCount = 0
    val context = currentCoroutineContext()

    try {
        memScoped {
            for (target in batch) {
                context.ensureActive()
                val fd = socket(AF_INET, SOCK_STREAM, 0)
                if (fd < 0) continue

                val flags = fcntl(fd, F_GETFL, 0)
                if (flags < 0 || fcntl(fd, F_SETFL, flags or O_NONBLOCK) < 0) {
                    close(fd)
                    continue
                }

                val addr = alloc<sockaddr_in>()
                addr.sin_len = sizeOf<sockaddr_in>().toUByte()
                addr.sin_family = AF_INET.toUByte()
                addr.sin_port = hostPortToNetworkOrder(target.port)
                if (inet_pton(AF_INET, target.host, addr.sin_addr.ptr) != 1) {
                    close(fd)
                    continue
                }

                val rc = connect(fd, addr.ptr.reinterpret<sockaddr>(), sizeOf<sockaddr_in>().convert())
                if (rc == 0) {
                    openTargets += target
                    close(fd)
                } else if (errno == EINPROGRESS) {
                    pendingFds[pendingCount] = fd
                    pendingTargets[pendingCount] = target
                    pendingCount += 1
                } else {
                    close(fd)
                }
            }

            if (pendingCount > 0) {
                val pollFds = allocArray<pollfd>(pendingCount)
                val mark = TimeSource.Monotonic.markNow()
                val budgetMs = timeoutMillis.coerceAtLeast(50).toLong()
                var activeCount = pendingCount

                while (activeCount > 0) {
                    context.ensureActive()
                    val elapsedMs = mark.elapsedNow().inWholeMilliseconds
                    val remainingMs = (budgetMs - elapsedMs).toInt()
                    if (remainingMs <= 0) break

                    for (i in 0 until pendingCount) {
                        pollFds[i].fd = pendingFds[i]
                        pollFds[i].events = if (pendingFds[i] >= 0) POLLOUT.toShort() else 0
                        pollFds[i].revents = 0
                    }

                    val ready = poll(pollFds, pendingCount.convert(), remainingMs.coerceAtMost(80))
                    if (ready <= 0) continue

                    for (i in 0 until pendingCount) {
                        val fd = pendingFds[i]
                        if (fd < 0) continue
                        val revents = pollFds[i].revents.toInt()
                        if (revents == 0) continue

                        if ((revents and (POLLERR or POLLHUP or POLLNVAL)) == 0 && (revents and POLLOUT) != 0) {
                            val err = alloc<IntVar>()
                            val errLen = alloc<socklen_tVar>()
                            errLen.value = sizeOf<IntVar>().convert()
                            val ok = getsockopt(fd, SOL_SOCKET, SO_ERROR, err.ptr, errLen.ptr) == 0 &&
                                err.value == 0
                            if (ok) {
                                pendingTargets[i]?.let { openTargets += it }
                            }
                        }

                        close(fd)
                        pendingFds[i] = -1
                        activeCount -= 1
                    }
                }
            }
        }
    } finally {
        for (i in 0 until pendingCount) {
            if (pendingFds[i] >= 0) {
                close(pendingFds[i])
                pendingFds[i] = -1
            }
        }
    }
    return openTargets
}

/** 将主机端口号转换为网络字节序（大端）的 16 位无符号值。 */
private fun hostPortToNetworkOrder(port: Int): UShort =
    (((port and 0xFF) shl 8) or ((port ushr 8) and 0xFF)).toUShort()
