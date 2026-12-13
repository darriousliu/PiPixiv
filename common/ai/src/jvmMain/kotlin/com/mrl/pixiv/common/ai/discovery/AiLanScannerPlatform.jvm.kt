package com.mrl.pixiv.common.ai.discovery

import io.ktor.client.HttpClient

internal actual suspend fun openLanScanSession(
    includeSubnets: Boolean,
): AiLanScanPlatformSession {
    val subnets = if (includeSubnets) discoverSubnetsViaNetworkInterfaces() else emptyList()
    return JvmLanScanSession(
        subnets = subnets,
        httpClient = createOkHttpProbeClient(),
    )
}

private class JvmLanScanSession(
    override val subnets: List<LocalIpv4Subnet>,
    override val httpClient: HttpClient,
) : AiLanScanPlatformSession {
    override val maxScanSubnets: Int = 2
    override val portScanConcurrency: Int = 4

    override suspend fun probeOpenTcpPorts(
        targets: List<TcpProbeTarget>,
        timeoutMillis: Int,
    ): List<TcpProbeTarget> = probeOpenTcpPortsWithSelector(targets, timeoutMillis, batchSize = 128)

    override fun close() {
        httpClient.close()
    }
}
