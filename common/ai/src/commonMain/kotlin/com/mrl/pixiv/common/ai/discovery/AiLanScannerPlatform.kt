package com.mrl.pixiv.common.ai.discovery

import io.ktor.client.HttpClient

/** 活跃私有 IPv4 网段信息。 */
internal data class LocalIpv4Subnet(
    val interfaceName: String,
    val localAddress: Int,
    val prefixLength: Int,
)

/** 单个 TCP 端口探测目标。 */
internal data class TcpProbeTarget(
    val host: String,
    val port: Int,
)

/**
 * 平台专属的局域网扫描会话。
 *
 * 在 Android 上绑定物理 Wi-Fi/以太网 Network，使 TCP 探测与 HTTP 指纹请求都能绕过系统 VPN TUN；
 * 在 JVM 桌面与 iOS 上提供对应的高效直连探测实现。
 */
internal interface AiLanScanPlatformSession : AutoCloseable {
    val subnets: List<LocalIpv4Subnet>
    val maxScanSubnets: Int
    val portScanConcurrency: Int
    val httpClient: HttpClient

    suspend fun probeOpenTcpPorts(
        targets: List<TcpProbeTarget>,
        timeoutMillis: Int,
    ): List<TcpProbeTarget>
}

/** 打开一次本机或局域网扫描会话，使用完毕必须调用 [AiLanScanPlatformSession.close]。 */
internal expect suspend fun openLanScanSession(
    includeSubnets: Boolean,
): AiLanScanPlatformSession

/** 判断网卡名是否属于 VPN、虚拟网卡、热点或蜂窝网络接口。 */
internal fun isExcludedInterfaceName(name: String): Boolean {
    val lower = name.lowercase()
    return EXCLUDED_INTERFACE_PREFIXES.any { lower.startsWith(it) }
}

/** 判断大端序 32 位 IPv4 是否属于 RFC1918 私有局域网地址。 */
internal fun isPrivateLanIpv4(address: Int): Boolean {
    val b0 = (address ushr 24) and 0xFF
    val b1 = (address ushr 16) and 0xFF
    return b0 == 10 ||
        (b0 == 172 && b1 in 16..31) ||
        (b0 == 192 && b1 == 168)
}

/** 将大端序 32 位 IPv4 转为点分十进制文本。 */
internal fun ipv4ToString(address: Int): String {
    val b0 = (address ushr 24) and 0xFF
    val b1 = (address ushr 16) and 0xFF
    val b2 = (address ushr 8) and 0xFF
    val b3 = address and 0xFF
    return "$b0.$b1.$b2.$b3"
}

/** 将 4 个字节组装为大端序 32 位 IPv4。 */
internal fun ipv4FromBytes(b0: Int, b1: Int, b2: Int, b3: Int): Int =
    ((b0 and 0xFF) shl 24) or
        ((b1 and 0xFF) shl 16) or
        ((b2 and 0xFF) shl 8) or
        (b3 and 0xFF)

/** 将点分十进制 IPv4 文本直接解析为 4 字节数组，避免触发系统域名解析。 */
internal fun parseIpv4Bytes(host: String): ByteArray? {
    val parts = host.split('.')
    if (parts.size != 4) return null
    val bytes = ByteArray(4)
    for (i in 0 until 4) {
        val value = parts[i].toIntOrNull() ?: return null
        if (value !in 0..255) return null
        bytes[i] = value.toByte()
    }
    return bytes
}

/**
 * 将活跃局域网子网展开为待扫描的主机 IPv4 列表。
 *
 * - 掩码小于 /24（如 /16、/20）时按本机所在 /24 裁剪，最多 254 个主机，避免扫描耗时过长。
 * - 自动跳过网络号、广播地址和本机自身 IP，并按距离本机和常用地址优先级排序、去重。
 */
internal fun expandLanHosts(
    subnets: List<LocalIpv4Subnet>,
    maxSubnets: Int = MAX_SCAN_SUBNETS,
): List<String> {
    if (subnets.isEmpty()) return emptyList()
    val localAddresses = subnets.map { it.localAddress }.toSet()
    val prioritizedSubnets = subnets
        .filter { isPrivateLanIpv4(it.localAddress) }
        .sortedBy { interfacePriority(it.interfaceName) }
        .distinctBy { subnet ->
            val effectivePrefix = subnet.prefixLength.coerceIn(MIN_EFFECTIVE_PREFIX, MAX_EFFECTIVE_PREFIX)
            val mask = prefixToMask(effectivePrefix)
            subnet.localAddress and mask
        }
        .take(maxSubnets.coerceAtLeast(1))

    val result = LinkedHashSet<String>()
    for (subnet in prioritizedSubnets) {
        val effectivePrefix = subnet.prefixLength.coerceIn(MIN_EFFECTIVE_PREFIX, MAX_EFFECTIVE_PREFIX)
        val mask = prefixToMask(effectivePrefix)
        val network = subnet.localAddress and mask
        val hostMask = mask.inv()
        val hostCount = hostMask - 1
        if (hostCount <= 0) continue

        val localHostOffset = subnet.localAddress and hostMask
        // 先放相邻地址，再补齐同网段其余主机，方便常见局域网设备更快被发现。
        val offsets = ArrayList<Int>(hostCount)
        for (delta in 1..16) {
            val plus = localHostOffset + delta
            if (plus in 1..hostCount) offsets.add(plus)
            val minus = localHostOffset - delta
            if (minus in 1..hostCount) offsets.add(minus)
        }
        for (offset in 1..hostCount) {
            offsets.add(offset)
        }
        for (offset in offsets) {
            val candidate = network or offset
            if (candidate in localAddresses) continue
            result.add(ipv4ToString(candidate))
        }
    }
    return result.toList()
}

private fun prefixToMask(prefixLength: Int): Int {
    if (prefixLength <= 0) return 0
    if (prefixLength >= 32) return -1
    return -1 shl (32 - prefixLength)
}

private fun interfacePriority(name: String): Int {
    val lower = name.lowercase()
    return when {
        lower.startsWith("en") || lower.startsWith("wlan") || lower.startsWith("wifi") -> 0
        lower.startsWith("eth") -> 1
        else -> 2
    }
}

private const val MIN_EFFECTIVE_PREFIX = 24
private const val MAX_EFFECTIVE_PREFIX = 30
private const val MAX_SCAN_SUBNETS = 2

private val EXCLUDED_INTERFACE_PREFIXES = listOf(
    "lo",
    "tun",
    "tap",
    "utun",
    "ppp",
    "ipsec",
    "rmnet",
    "v4-",
    "clat",
    "seth_",
    "ccmni",
    "pdp_ip",
    "p2p",
    "dummy",
    "swlan",
    "ap",
    "ncm",
    "rndis",
    "awdl",
    "llw",
    "anpi",
    "bridge",
    "docker",
    "br-",
    "veth",
    "virbr",
    "vmnet",
    "vboxnet",
    "tailscale",
    "wg",
    "zt",
)
