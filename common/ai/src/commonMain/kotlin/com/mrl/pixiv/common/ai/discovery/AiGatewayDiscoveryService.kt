package com.mrl.pixiv.common.ai.discovery

import com.mrl.pixiv.common.ai.AiGatewayPreset
import com.mrl.pixiv.common.ai.AiGatewayScanTier
import com.mrl.pixiv.common.ai.AiLocalNetworkAccessGate
import com.mrl.pixiv.common.ai.AiLocalNetworkAccessState
import com.mrl.pixiv.common.ai.AiServicePresets
import com.mrl.pixiv.common.ai.LOCALHOST_LOOPBACK
import com.mrl.pixiv.common.data.setting.AiProvider
import io.ktor.client.HttpClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.annotation.Single

/** 已发现的网关位置范围。 */
enum class AiGatewayScope {
    LOCAL,
    LAN,
}

/** 本机探测或局域网扫描发现的兼容 LLM 网关。 */
data class DiscoveredAiGateway(
    val gateway: AiGatewayPreset,
    val host: String,
    val port: Int,
    val scope: AiGatewayScope,
    val endpoint: String,
    val modelCount: Int? = null,
    val requiresAuth: Boolean = false,
    val detectedName: String? = null,
) {
    val displayTitle: String
        get() = detectedName?.takeIf { it.isNotBlank() } ?: gateway.displayName
}

/** 局域网扫描状态。 */
enum class AiLanScanState {
    IDLE,
    SCANNING,
    COMPLETED,
    NO_LOCAL_NETWORK,
    PERMISSION_DENIED,
}

/** 局域网流式扫描进度快照。 */
data class AiLanScanProgress(
    val scannedSteps: Int = 0,
    val totalSteps: Int = 0,
    val services: List<DiscoveredAiGateway> = emptyList(),
    val state: AiLanScanState = AiLanScanState.IDLE,
)

private data class PortScanGroup(
    val port: Int,
    val tier: AiGatewayScanTier,
    val candidates: List<AiGatewayPreset>,
)

/**
 * 本机与局域网 LLM 网关发现服务。
 *
 * 探测连接始终强制直连并在 Android 上绑定物理局域网网卡以绕过 VPN TUN，
 * 同端口候选合并扫描并按当前 [AiProvider] 仅返回支持对应协议的网关。
 */
@Single
class AiGatewayDiscoveryService {
    suspend fun probeLocalhost(provider: AiProvider): List<DiscoveredAiGateway> {
        val candidates = AiServicePresets.gatewayPresetsFor(provider)
        if (candidates.isEmpty()) return emptyList()

        val session = openLanScanSession(includeSubnets = false)
        return try {
            probeLocalhostWith(
                provider = provider,
                candidates = candidates,
                probePorts = session::probeOpenTcpPorts,
                httpClient = session.httpClient,
            )
        } finally {
            session.close()
        }
    }

    fun scanLan(provider: AiProvider): Flow<AiLanScanProgress> = flow {
        emit(AiLanScanProgress(state = AiLanScanState.SCANNING))

        AiLocalNetworkAccessGate.requestAccess(retryDenied = true)
        val accessState = AiLocalNetworkAccessGate.state.first {
            it == AiLocalNetworkAccessState.GRANTED || it == AiLocalNetworkAccessState.DENIED
        }
        if (accessState != AiLocalNetworkAccessState.GRANTED) {
            emit(AiLanScanProgress(state = AiLanScanState.PERMISSION_DENIED))
            return@flow
        }

        val session = openLanScanSession(includeSubnets = true)
        try {
            scanLanWith(
                provider = provider,
                discoverSubnets = { session.subnets },
                maxScanSubnets = session.maxScanSubnets,
                portScanConcurrency = session.portScanConcurrency,
                probePorts = session::probeOpenTcpPorts,
                httpClient = session.httpClient,
            ).collect { progress ->
                emit(progress)
            }
        } finally {
            session.close()
        }
    }

    internal suspend fun probeLocalhostWith(
        provider: AiProvider,
        candidates: List<AiGatewayPreset>,
        probePorts: suspend (List<TcpProbeTarget>, Int) -> List<TcpProbeTarget>,
        httpClient: HttpClient,
    ): List<DiscoveredAiGateway> {
        val groups = groupCandidatesByPort(candidates)
        val candidatesByPort = groups.associate { it.port to it.candidates }
        val targets = groups.map { TcpProbeTarget(LOCALHOST_LOOPBACK, it.port) }
        val openPorts = probePorts(targets, LOCALHOST_TCP_TIMEOUT_MS)
        if (openPorts.isEmpty()) return emptyList()

        val verified = verifyTargets(
            provider = provider,
            scope = AiGatewayScope.LOCAL,
            openTargets = openPorts,
            candidatesByPort = candidatesByPort,
            httpClient = httpClient,
        )
        val orderById = candidates.mapIndexed { index, preset -> preset.id to index }.toMap()
        return verified.sortedBy { orderById[it.gateway.id] ?: Int.MAX_VALUE }
    }

    internal fun scanLanWith(
        provider: AiProvider,
        discoverSubnets: suspend () -> List<LocalIpv4Subnet>,
        probePorts: suspend (List<TcpProbeTarget>, Int) -> List<TcpProbeTarget>,
        httpClient: HttpClient,
        maxScanSubnets: Int = 2,
        portScanConcurrency: Int = DEFAULT_PORT_SCAN_CONCURRENCY,
    ): Flow<AiLanScanProgress> = channelFlow {
        val candidates = AiServicePresets.gatewayPresetsFor(provider)
        val portGroups = groupCandidatesByPort(candidates)
        if (portGroups.isEmpty()) {
            send(AiLanScanProgress(state = AiLanScanState.COMPLETED))
            return@channelFlow
        }

        val subnets = discoverSubnets()
        val hosts = expandLanHosts(subnets, maxSubnets = maxScanSubnets)
        if (hosts.isEmpty()) {
            send(AiLanScanProgress(state = AiLanScanState.NO_LOCAL_NETWORK))
            return@channelFlow
        }

        val orderById = candidates.mapIndexed { index, preset -> preset.id to index }.toMap()
        val candidatesByPort = portGroups.associate { it.port to it.candidates }
        val totalSteps = portGroups.size
        val discovered = LinkedHashMap<String, DiscoveredAiGateway>()
        val stateMutex = Mutex()
        val portSemaphore = Semaphore(portScanConcurrency.coerceAtLeast(1))
        var scannedSteps = 0

        send(
            AiLanScanProgress(
                scannedSteps = 0,
                totalSteps = totalSteps,
                services = emptyList(),
                state = AiLanScanState.SCANNING,
            )
        )

        coroutineScope {
            portGroups.forEach { group ->
                launch {
                    portSemaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        val targets = hosts.map { host -> TcpProbeTarget(host, group.port) }
                        val openTargets = probePorts(targets, LAN_TCP_TIMEOUT_MS)
                        val verified = if (openTargets.isNotEmpty()) {
                            // 若单端口在局域网内返回异常大量“开放”主机（如未绕过的透明代理/TUN 假握手），截断抽检并限制总预算。
                            val verifyList = if (openTargets.size > MAX_PLAUSIBLE_OPEN_HOSTS_PER_PORT) {
                                openTargets.take(FALLBACK_SAMPLE_HOST_LIMIT)
                            } else {
                                openTargets
                            }
                            verifyTargetsWithBudget(
                                provider = provider,
                                scope = AiGatewayScope.LAN,
                                openTargets = verifyList,
                                candidatesByPort = candidatesByPort,
                                httpClient = httpClient,
                                budgetMillis = PER_PORT_VERIFY_BUDGET_MS,
                            )
                        } else {
                            emptyList()
                        }

                        val snapshot = stateMutex.withLock {
                            verified.forEach { service ->
                                discovered["${service.host}:${service.port}"] = service
                            }
                            scannedSteps += 1
                            AiLanScanProgress(
                                scannedSteps = scannedSteps,
                                totalSteps = totalSteps,
                                services = discovered.values.sortedWith(
                                    compareBy<DiscoveredAiGateway>(
                                        { orderById[it.gateway.id] ?: Int.MAX_VALUE },
                                        { it.host },
                                        { it.port },
                                    )
                                ),
                                state = AiLanScanState.SCANNING,
                            )
                        }
                        send(snapshot)
                    }
                }
            }
        }

        val finalServices = stateMutex.withLock {
            discovered.values.sortedWith(
                compareBy<DiscoveredAiGateway>(
                    { orderById[it.gateway.id] ?: Int.MAX_VALUE },
                    { it.host },
                    { it.port },
                )
            )
        }
        send(
            AiLanScanProgress(
                scannedSteps = totalSteps,
                totalSteps = totalSteps,
                services = finalServices,
                state = AiLanScanState.COMPLETED,
            )
        )
    }

    private fun groupCandidatesByPort(candidates: List<AiGatewayPreset>): List<PortScanGroup> {
        val grouped = LinkedHashMap<Int, MutableList<AiGatewayPreset>>()
        candidates.forEach { preset ->
            grouped.getOrPut(preset.defaultPort) { mutableListOf() }.add(preset)
        }
        return grouped.entries.map { (port, list) ->
            val tier = if (list.any { it.scanTier == AiGatewayScanTier.PRIMARY }) {
                AiGatewayScanTier.PRIMARY
            } else {
                AiGatewayScanTier.SECONDARY
            }
            PortScanGroup(port = port, tier = tier, candidates = list)
        }.sortedBy { if (it.tier == AiGatewayScanTier.PRIMARY) 0 else 1 }
    }

    private suspend fun verifyTargetsWithBudget(
        provider: AiProvider,
        scope: AiGatewayScope,
        openTargets: List<TcpProbeTarget>,
        candidatesByPort: Map<Int, List<AiGatewayPreset>>,
        httpClient: HttpClient,
        budgetMillis: Long,
    ): List<DiscoveredAiGateway> {
        val collected = mutableListOf<DiscoveredAiGateway>()
        val mutex = Mutex()
        withTimeoutOrNull(budgetMillis) {
            verifyTargets(
                provider = provider,
                scope = scope,
                openTargets = openTargets,
                candidatesByPort = candidatesByPort,
                httpClient = httpClient,
                onDiscovered = { discovered ->
                    mutex.withLock { collected.add(discovered) }
                },
            )
        }
        return collected
    }

    private suspend fun verifyTargets(
        provider: AiProvider,
        scope: AiGatewayScope,
        openTargets: List<TcpProbeTarget>,
        candidatesByPort: Map<Int, List<AiGatewayPreset>>,
        httpClient: HttpClient,
        onDiscovered: (suspend (DiscoveredAiGateway) -> Unit)? = null,
    ): List<DiscoveredAiGateway> = coroutineScope {
        val semaphore = Semaphore(HTTP_PROBE_CONCURRENCY)
        openTargets.map { target ->
            async {
                val portCandidates = candidatesByPort[target.port] ?: return@async null
                semaphore.withPermit {
                    val result = fingerprintPort(
                        host = target.host,
                        port = target.port,
                        candidates = portCandidates,
                        scope = scope,
                        httpClient = httpClient,
                    ) ?: return@withPermit null
                    val endpoint = result.gateway.endpointFor(provider, target.host, target.port)
                        ?: return@withPermit null
                    DiscoveredAiGateway(
                        gateway = result.gateway,
                        host = target.host,
                        port = target.port,
                        scope = scope,
                        endpoint = endpoint,
                        modelCount = result.modelCount,
                        requiresAuth = result.requiresAuth,
                        detectedName = result.detectedName,
                    ).also { discovered ->
                        onDiscovered?.invoke(discovered)
                    }
                }
            }
        }.awaitAll().filterNotNull()
    }
}

private const val LOCALHOST_TCP_TIMEOUT_MS = 180
private const val LAN_TCP_TIMEOUT_MS = 220
private const val DEFAULT_PORT_SCAN_CONCURRENCY = 3
private const val HTTP_PROBE_CONCURRENCY = 16
private const val MAX_PLAUSIBLE_OPEN_HOSTS_PER_PORT = 24
private const val FALLBACK_SAMPLE_HOST_LIMIT = 12
private const val PER_PORT_VERIFY_BUDGET_MS = 2_500L
