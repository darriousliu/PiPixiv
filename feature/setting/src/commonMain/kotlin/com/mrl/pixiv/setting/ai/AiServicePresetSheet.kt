@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.mrl.pixiv.setting.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NetworkWifi
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.ai.AiGatewayPreset
import com.mrl.pixiv.common.ai.AiOnlineServicePreset
import com.mrl.pixiv.common.ai.AiOnlineServicePresetId
import com.mrl.pixiv.common.ai.AiServicePresets
import com.mrl.pixiv.common.ai.ResolvedAiServicePreset
import com.mrl.pixiv.common.ai.discovery.AiLanScanProgress
import com.mrl.pixiv.common.ai.discovery.AiLanScanState
import com.mrl.pixiv.common.ai.discovery.DiscoveredAiGateway
import com.mrl.pixiv.common.compose.theme.sheetMenu
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_lan_rescan_action
import com.mrl.pixiv.strings.ai_lan_scan_empty_desc
import com.mrl.pixiv.strings.ai_lan_scan_empty_title
import com.mrl.pixiv.strings.ai_lan_scan_entry_desc
import com.mrl.pixiv.strings.ai_lan_scan_entry_title
import com.mrl.pixiv.strings.ai_lan_scan_no_network_desc
import com.mrl.pixiv.strings.ai_lan_scan_no_network_title
import com.mrl.pixiv.strings.ai_lan_scan_permission_denied_desc
import com.mrl.pixiv.strings.ai_lan_scan_permission_denied_title
import com.mrl.pixiv.strings.ai_lan_scanning_progress
import com.mrl.pixiv.strings.ai_lan_scanning_title
import com.mrl.pixiv.strings.ai_lan_stop_action
import com.mrl.pixiv.strings.ai_local_probing_desc
import com.mrl.pixiv.strings.ai_local_probing_title
import com.mrl.pixiv.strings.ai_local_scan_empty_desc
import com.mrl.pixiv.strings.ai_local_scan_empty_title
import com.mrl.pixiv.strings.ai_online_preset_aliyun_bailian
import com.mrl.pixiv.strings.ai_online_preset_anthropic
import com.mrl.pixiv.strings.ai_online_preset_baidu_qianfan
import com.mrl.pixiv.strings.ai_online_preset_deepseek
import com.mrl.pixiv.strings.ai_online_preset_google_gemini
import com.mrl.pixiv.strings.ai_online_preset_minimax
import com.mrl.pixiv.strings.ai_online_preset_moonshot_kimi
import com.mrl.pixiv.strings.ai_online_preset_openai
import com.mrl.pixiv.strings.ai_online_preset_openrouter
import com.mrl.pixiv.strings.ai_online_preset_siliconflow
import com.mrl.pixiv.strings.ai_online_preset_stepfun
import com.mrl.pixiv.strings.ai_online_preset_tencent_hunyuan
import com.mrl.pixiv.strings.ai_online_preset_volcengine_ark
import com.mrl.pixiv.strings.ai_online_preset_zhipu_bigmodel
import com.mrl.pixiv.strings.ai_service_preset_api_chat_only
import com.mrl.pixiv.strings.ai_service_preset_api_responses
import com.mrl.pixiv.strings.ai_service_preset_custom
import com.mrl.pixiv.strings.ai_service_preset_local_running
import com.mrl.pixiv.strings.ai_service_preset_models_count
import com.mrl.pixiv.strings.ai_service_preset_requires_key
import com.mrl.pixiv.strings.ai_service_presets_group_lan
import com.mrl.pixiv.strings.ai_service_presets_group_local
import com.mrl.pixiv.strings.ai_service_presets_group_online
import com.mrl.pixiv.strings.ai_service_presets_sheet_subtitle
import com.mrl.pixiv.strings.ai_service_presets_title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * 服务预设底部弹层：桌面端按「本机 → 局域网 → 在线」展示，移动端省略本机、按「局域网 → 在线」展示。
 * 单选后立即应用配置并收起弹层。
 */
@Composable
internal fun AiServicePresetSheet(
    currentConfig: AiTranslationConfig,
    isDesktop: Boolean,
    probeLocalGateways: suspend (AiProvider) -> List<DiscoveredAiGateway>,
    scanLanGateways: (AiProvider) -> Flow<AiLanScanProgress>,
    onSelectOnlinePreset: (AiOnlineServicePreset) -> Unit,
    onSelectLocalGateway: (DiscoveredAiGateway) -> Unit,
    onSelectLanGateway: (DiscoveredAiGateway) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val provider = currentConfig.provider
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var localRunning by remember(provider, isDesktop) { mutableStateOf<List<DiscoveredAiGateway>>(emptyList()) }
    var isProbingLocal by remember(provider, isDesktop) { mutableStateOf(isDesktop) }
    var localProbeJob by remember { mutableStateOf<Job?>(null) }
    var lanProgress by remember(provider) { mutableStateOf(AiLanScanProgress()) }
    var scanJob by remember { mutableStateOf<Job?>(null) }

    fun startLocalProbe() {
        localProbeJob?.cancel()
        if (!isDesktop) {
            localRunning = emptyList()
            isProbingLocal = false
            return
        }
        isProbingLocal = true
        localProbeJob = scope.launch {
            try {
                localRunning = probeLocalGateways(provider)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                localRunning = emptyList()
            } finally {
                isProbingLocal = false
            }
        }
    }

    LaunchedEffect(provider, isDesktop) {
        startLocalProbe()
    }

    DisposableEffect(Unit) {
        onDispose {
            localProbeJob?.cancel()
            scanJob?.cancel()
        }
    }

    fun startLanScan() {
        scanJob?.cancel()
        scanJob = scope.launch {
            try {
                scanLanGateways(provider).collect { progress ->
                    lanProgress = progress
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                lanProgress = lanProgress.copy(state = AiLanScanState.COMPLETED)
            }
        }
    }

    fun stopLanScan() {
        scanJob?.cancel()
        scanJob = null
        if (lanProgress.state == AiLanScanState.SCANNING) {
            lanProgress = lanProgress.copy(state = AiLanScanState.COMPLETED)
        }
    }

    fun dismissAndApply(action: () -> Unit) {
        localProbeJob?.cancel()
        localProbeJob = null
        scanJob?.cancel()
        scanJob = null
        action()
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) onDismissRequest()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            localProbeJob?.cancel()
            localProbeJob = null
            scanJob?.cancel()
            scanJob = null
            onDismissRequest()
        },
        modifier = modifier,
        sheetState = sheetState,
    ) {
        AiServicePresetSheetContent(
            currentConfig = currentConfig,
            isDesktop = isDesktop,
            localRunningGateways = localRunning,
            isProbingLocal = isProbingLocal,
            lanProgress = lanProgress,
            onRetryLocalProbe = ::startLocalProbe,
            onStartLanScan = ::startLanScan,
            onStopLanScan = ::stopLanScan,
            onSelectOnlinePreset = { preset -> dismissAndApply { onSelectOnlinePreset(preset) } },
            onSelectLocalGateway = { discovered -> dismissAndApply { onSelectLocalGateway(discovered) } },
            onSelectLanGateway = { discovered -> dismissAndApply { onSelectLanGateway(discovered) } },
        )
    }
}

/** 服务预设底部弹层内容，供生产弹层与离线 Preview 共同调用。 */
@Composable
internal fun AiServicePresetSheetContent(
    currentConfig: AiTranslationConfig,
    isDesktop: Boolean,
    localRunningGateways: List<DiscoveredAiGateway>,
    isProbingLocal: Boolean,
    lanProgress: AiLanScanProgress,
    onRetryLocalProbe: () -> Unit,
    onStartLanScan: () -> Unit,
    onStopLanScan: () -> Unit,
    onSelectOnlinePreset: (AiOnlineServicePreset) -> Unit,
    onSelectLocalGateway: (DiscoveredAiGateway) -> Unit,
    onSelectLanGateway: (DiscoveredAiGateway) -> Unit,
    modifier: Modifier = Modifier,
) {
    val provider = currentConfig.provider
    val onlinePresets = remember(provider) { AiServicePresets.onlinePresetsFor(provider) }
    val gatewayPresets = remember(provider) { AiServicePresets.gatewayPresetsFor(provider) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(RStrings.ai_service_presets_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(
                    RStrings.ai_service_presets_sheet_subtitle,
                    provider.toDisplayName(),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (isDesktop && gatewayPresets.isNotEmpty()) {
                LocalGatewaysSection(
                    provider = provider,
                    currentEndpoint = currentConfig.endpoint,
                    currentPresetId = currentConfig.endpointPresetId,
                    runningGateways = localRunningGateways,
                    isProbing = isProbingLocal,
                    onRetry = onRetryLocalProbe,
                    onSelect = onSelectLocalGateway,
                )
            }

            if (gatewayPresets.isNotEmpty()) {
                LanGatewaysSection(
                    provider = provider,
                    currentEndpoint = currentConfig.endpoint,
                    currentPresetId = currentConfig.endpointPresetId,
                    progress = lanProgress,
                    onStartScan = onStartLanScan,
                    onStopScan = onStopLanScan,
                    onSelect = onSelectLanGateway,
                )
            }

            if (onlinePresets.isNotEmpty()) {
                OnlinePresetsSection(
                    provider = provider,
                    currentEndpoint = currentConfig.endpoint,
                    presets = onlinePresets,
                    onSelect = onSelectOnlinePreset,
                )
            }
        }
    }
}

@Composable
private fun LocalGatewaysSection(
    provider: AiProvider,
    currentEndpoint: String,
    currentPresetId: String?,
    runningGateways: List<DiscoveredAiGateway>,
    isProbing: Boolean,
    onRetry: () -> Unit,
    onSelect: (DiscoveredAiGateway) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetSectionHeader(
            title = stringResource(RStrings.ai_service_presets_group_local),
            trailing = when {
                isProbing && runningGateways.isNotEmpty() -> {
                    {
                        Box(
                            modifier = Modifier.size(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator(modifier = Modifier.size(16.dp))
                        }
                    }
                }

                !isProbing && runningGateways.isNotEmpty() -> {
                    {
                        TextButton(onClick = onRetry) {
                            Text(stringResource(RStrings.ai_lan_rescan_action))
                        }
                    }
                }

                else -> null
            },
        )
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            when {
                runningGateways.isNotEmpty() -> {
                    runningGateways.forEachIndexed { index, discovered ->
                        val isSelected = isGatewayRowSelected(
                            currentEndpoint = currentEndpoint,
                            currentPresetId = currentPresetId,
                            gateway = discovered.gateway,
                            rowEndpoint = discovered.endpoint,
                            isSharedPort = false,
                        )
                        PresetSheetItem(
                            index = index,
                            count = runningGateways.size,
                            title = discovered.displayTitle,
                            subtitle = cleanEndpointDisplay(discovered.endpoint),
                            meta = buildGatewayMeta(
                                provider = provider,
                                supportsResponsesApi = discovered.gateway.supportsOpenAiResponsesApi,
                                modelCount = discovered.modelCount,
                                requiresAuth = discovered.requiresAuth,
                            ),
                            leadingIcon = Icons.Rounded.Dns,
                            selected = isSelected,
                            statusLabel = if (!isSelected) {
                                stringResource(RStrings.ai_service_preset_local_running)
                            } else {
                                null
                            },
                            onClick = { onSelect(discovered) },
                        )
                    }
                }

                isProbing -> {
                    SegmentedListItem(
                        onClick = {},
                        shapes = ListItemDefaults.segmentedShapes(0, 1),
                        colors = sheetSegmentColors(),
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Dns,
                                contentDescription = null,
                            )
                        },
                        supportingContent = {
                            Text(stringResource(RStrings.ai_local_probing_desc))
                        },
                        trailingContent = {
                            LoadingIndicator(modifier = Modifier.size(20.dp))
                        },
                        content = { Text(stringResource(RStrings.ai_local_probing_title)) },
                    )
                }

                else -> {
                    PresetSheetItem(
                        index = 0,
                        count = 1,
                        title = stringResource(RStrings.ai_local_scan_empty_title),
                        subtitle = stringResource(RStrings.ai_local_scan_empty_desc),
                        leadingIcon = Icons.Rounded.Dns,
                        selected = false,
                        onClick = onRetry,
                    )
                }
            }
        }
    }
}

@Composable
private fun LanGatewaysSection(
    provider: AiProvider,
    currentEndpoint: String,
    currentPresetId: String?,
    progress: AiLanScanProgress,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onSelect: (DiscoveredAiGateway) -> Unit,
) {
    val isScanning = progress.state == AiLanScanState.SCANNING
    // 仅在扫描中或已有发现结果时显示标题栏操作，避免与组内单行重试入口重复。
    val showHeaderAction = isScanning ||
        (progress.state == AiLanScanState.COMPLETED && progress.services.isNotEmpty())

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetSectionHeader(
            title = stringResource(RStrings.ai_service_presets_group_lan),
            trailing = if (showHeaderAction) {
                {
                    TextButton(
                        onClick = if (isScanning) onStopScan else onStartScan,
                    ) {
                        Text(
                            text = stringResource(
                                if (isScanning) {
                                    RStrings.ai_lan_stop_action
                                } else {
                                    RStrings.ai_lan_rescan_action
                                }
                            )
                        )
                    }
                }
            } else {
                null
            },
        )

        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            when (progress.state) {
                AiLanScanState.IDLE -> {
                    PresetSheetItem(
                        index = 0,
                        count = 1,
                        title = stringResource(RStrings.ai_lan_scan_entry_title),
                        subtitle = stringResource(RStrings.ai_lan_scan_entry_desc),
                        leadingIcon = Icons.Rounded.Search,
                        selected = false,
                        onClick = onStartScan,
                    )
                }

                AiLanScanState.SCANNING -> {
                    val rowCount = 1 + progress.services.size
                    val progressText = if (progress.totalSteps > 0) {
                        stringResource(
                            RStrings.ai_lan_scanning_progress,
                            progress.scannedSteps,
                            progress.totalSteps,
                        )
                    } else {
                        stringResource(RStrings.ai_lan_scan_entry_desc)
                    }
                    SegmentedListItem(
                        onClick = onStopScan,
                        shapes = ListItemDefaults.segmentedShapes(0, rowCount),
                        colors = sheetSegmentColors(),
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.NetworkWifi,
                                contentDescription = null,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = progressText,
                                style = MaterialTheme.typography.bodyMedium.tabularNumbers,
                            )
                        },
                        trailingContent = {
                            LoadingIndicator(modifier = Modifier.size(20.dp))
                        },
                        content = { Text(stringResource(RStrings.ai_lan_scanning_title)) },
                    )
                    progress.services.forEachIndexed { idx, discovered ->
                        val isSelected = isGatewayRowSelected(
                            currentEndpoint = currentEndpoint,
                            currentPresetId = currentPresetId,
                            gateway = discovered.gateway,
                            rowEndpoint = discovered.endpoint,
                            isSharedPort = false,
                        )
                        PresetSheetItem(
                            index = idx + 1,
                            count = rowCount,
                            title = discovered.displayTitle,
                            subtitle = cleanEndpointDisplay(discovered.endpoint),
                            meta = buildGatewayMeta(
                                provider = provider,
                                supportsResponsesApi = discovered.gateway.supportsOpenAiResponsesApi,
                                modelCount = discovered.modelCount,
                                requiresAuth = discovered.requiresAuth,
                            ),
                            leadingIcon = Icons.Rounded.Router,
                            selected = isSelected,
                            onClick = { onSelect(discovered) },
                        )
                    }
                }

                AiLanScanState.COMPLETED -> {
                    if (progress.services.isEmpty()) {
                        PresetSheetItem(
                            index = 0,
                            count = 1,
                            title = stringResource(RStrings.ai_lan_scan_empty_title),
                            subtitle = stringResource(RStrings.ai_lan_scan_empty_desc),
                            leadingIcon = Icons.Rounded.NetworkWifi,
                            selected = false,
                            onClick = onStartScan,
                        )
                    } else {
                        progress.services.forEachIndexed { idx, discovered ->
                            val isSelected = isGatewayRowSelected(
                                currentEndpoint = currentEndpoint,
                                currentPresetId = currentPresetId,
                                gateway = discovered.gateway,
                                rowEndpoint = discovered.endpoint,
                                isSharedPort = false,
                            )
                            PresetSheetItem(
                                index = idx,
                                count = progress.services.size,
                                title = discovered.displayTitle,
                                subtitle = cleanEndpointDisplay(discovered.endpoint),
                                meta = buildGatewayMeta(
                                    provider = provider,
                                    supportsResponsesApi = discovered.gateway.supportsOpenAiResponsesApi,
                                    modelCount = discovered.modelCount,
                                    requiresAuth = discovered.requiresAuth,
                                ),
                                leadingIcon = Icons.Rounded.Router,
                                selected = isSelected,
                                onClick = { onSelect(discovered) },
                            )
                        }
                    }
                }

                AiLanScanState.NO_LOCAL_NETWORK -> {
                    PresetSheetItem(
                        index = 0,
                        count = 1,
                        title = stringResource(RStrings.ai_lan_scan_no_network_title),
                        subtitle = stringResource(RStrings.ai_lan_scan_no_network_desc),
                        leadingIcon = Icons.Rounded.Warning,
                        selected = false,
                        onClick = onStartScan,
                    )
                }

                AiLanScanState.PERMISSION_DENIED -> {
                    PresetSheetItem(
                        index = 0,
                        count = 1,
                        title = stringResource(RStrings.ai_lan_scan_permission_denied_title),
                        subtitle = stringResource(RStrings.ai_lan_scan_permission_denied_desc),
                        leadingIcon = Icons.Rounded.Warning,
                        selected = false,
                        onClick = onStartScan,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlinePresetsSection(
    provider: AiProvider,
    currentEndpoint: String,
    presets: List<AiOnlineServicePreset>,
    onSelect: (AiOnlineServicePreset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetSectionHeader(title = stringResource(RStrings.ai_service_presets_group_online))
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            presets.forEachIndexed { index, preset ->
                val endpoint = preset.endpointFor(provider) ?: return@forEachIndexed
                val isSelected = AiServicePresets.endpointsEqual(currentEndpoint, endpoint)
                PresetSheetItem(
                    index = index,
                    count = presets.size,
                    title = preset.id.toDisplayName(),
                    subtitle = cleanEndpointDisplay(endpoint),
                    meta = buildOnlineMeta(
                        provider = provider,
                        supportsResponsesApi = preset.supportsOpenAiResponsesApi,
                    ),
                    leadingIcon = Icons.Rounded.Cloud,
                    selected = isSelected,
                    onClick = { onSelect(preset) },
                )
            }
        }
    }
}

@Composable
private fun SheetSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        trailing?.invoke()
    }
}

@Composable
private fun PresetSheetItem(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    leadingIcon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    meta: String? = null,
    statusLabel: String? = null,
) {
    SegmentedListItem(
        onClick = onClick,
        modifier = modifier,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = sheetSegmentColors(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
            )
        },
        supportingContent = {
            if (meta == null) {
                Text(
                    text = subtitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = subtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingContent = when {
            selected -> {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            statusLabel != null -> {
                {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                    )
                }
            }

            else -> null
        },
        content = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
private fun sheetSegmentColors() = ListItemDefaults.segmentedColors(
    containerColor = MaterialTheme.colorScheme.sheetMenu,
    disabledContainerColor = MaterialTheme.colorScheme.sheetMenu,
)

private fun isGatewayRowSelected(
    currentEndpoint: String,
    currentPresetId: String?,
    gateway: AiGatewayPreset,
    rowEndpoint: String,
    isSharedPort: Boolean,
): Boolean {
    if (!AiServicePresets.endpointsEqual(currentEndpoint, rowEndpoint)) return false
    if (currentPresetId != null) return currentPresetId == gateway.id.storageId
    return !isSharedPort
}

private fun cleanEndpointDisplay(endpoint: String): String =
    endpoint.removePrefix("https://").removePrefix("http://")

@Composable
private fun buildOnlineMeta(
    provider: AiProvider,
    supportsResponsesApi: Boolean,
): String? {
    if (provider != AiProvider.OPENAI) return null
    return stringResource(
        if (supportsResponsesApi) {
            RStrings.ai_service_preset_api_responses
        } else {
            RStrings.ai_service_preset_api_chat_only
        }
    )
}

@Composable
private fun buildGatewayMeta(
    provider: AiProvider,
    supportsResponsesApi: Boolean,
    modelCount: Int?,
    requiresAuth: Boolean,
): String? {
    val parts = buildList {
        if (modelCount != null && modelCount > 0) {
            add(stringResource(RStrings.ai_service_preset_models_count, modelCount))
        } else if (requiresAuth) {
            add(stringResource(RStrings.ai_service_preset_requires_key))
        }
        if (provider == AiProvider.OPENAI) {
            add(
                stringResource(
                    if (supportsResponsesApi) {
                        RStrings.ai_service_preset_api_responses
                    } else {
                        RStrings.ai_service_preset_api_chat_only
                    }
                )
            )
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** 返回当前配置匹配预设的简短显示名，未匹配预设时返回「自定义」。 */
@Composable
internal fun currentPresetDisplayLabel(config: AiTranslationConfig): String {
    return when (val resolved = AiServicePresets.resolve(config)) {
        is ResolvedAiServicePreset.Online -> resolved.preset.id.toDisplayName()
        is ResolvedAiServicePreset.Gateway -> resolved.preset.displayName
        null -> stringResource(RStrings.ai_service_preset_custom)
    }
}

@Composable
internal fun AiOnlineServicePresetId.toDisplayName(): String = when (this) {
    AiOnlineServicePresetId.OPENAI -> stringResource(RStrings.ai_online_preset_openai)
    AiOnlineServicePresetId.ANTHROPIC -> stringResource(RStrings.ai_online_preset_anthropic)
    AiOnlineServicePresetId.GOOGLE_GEMINI -> stringResource(RStrings.ai_online_preset_google_gemini)
    AiOnlineServicePresetId.DEEPSEEK -> stringResource(RStrings.ai_online_preset_deepseek)
    AiOnlineServicePresetId.ALIYUN_BAILIAN -> stringResource(RStrings.ai_online_preset_aliyun_bailian)
    AiOnlineServicePresetId.VOLCENGINE_ARK -> stringResource(RStrings.ai_online_preset_volcengine_ark)
    AiOnlineServicePresetId.ZHIPU_BIGMODEL -> stringResource(RStrings.ai_online_preset_zhipu_bigmodel)
    AiOnlineServicePresetId.MOONSHOT_KIMI -> stringResource(RStrings.ai_online_preset_moonshot_kimi)
    AiOnlineServicePresetId.MINIMAX -> stringResource(RStrings.ai_online_preset_minimax)
    AiOnlineServicePresetId.SILICONFLOW -> stringResource(RStrings.ai_online_preset_siliconflow)
    AiOnlineServicePresetId.TENCENT_HUNYUAN -> stringResource(RStrings.ai_online_preset_tencent_hunyuan)
    AiOnlineServicePresetId.BAIDU_QIANFAN -> stringResource(RStrings.ai_online_preset_baidu_qianfan)
    AiOnlineServicePresetId.STEPFUN -> stringResource(RStrings.ai_online_preset_stepfun)
    AiOnlineServicePresetId.OPENROUTER -> stringResource(RStrings.ai_online_preset_openrouter)
}
