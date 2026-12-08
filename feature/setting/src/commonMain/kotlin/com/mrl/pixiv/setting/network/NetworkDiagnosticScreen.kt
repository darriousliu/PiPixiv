package com.mrl.pixiv.setting.network

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.theme.workCardInset
import com.mrl.pixiv.common.data.Constants.API_HOST
import com.mrl.pixiv.common.data.Constants.IMAGE_HOST
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.network.NetworkDiagnosticEvent
import com.mrl.pixiv.common.network.NetworkDiagnosticEventStatus
import com.mrl.pixiv.common.network.NetworkDiagnosticResult
import com.mrl.pixiv.common.network.NetworkDiagnosticRoute
import com.mrl.pixiv.common.network.NetworkDiagnosticSni
import com.mrl.pixiv.common.network.NetworkDiagnosticStage
import com.mrl.pixiv.common.network.NetworkDiagnosticStatus
import com.mrl.pixiv.common.network.NetworkDiagnosticTarget
import com.mrl.pixiv.common.network.NetworkSettings
import com.mrl.pixiv.common.network.networkSettings
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.copyToClipboard
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingGroupScope
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.setting.components.settingSegmentShapes
import com.mrl.pixiv.strings.app_api_proxy_title
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.image_source
import com.mrl.pixiv.strings.label_default
import com.mrl.pixiv.strings.network_diagnostic_api
import com.mrl.pixiv.strings.network_diagnostic_attempted_route_label
import com.mrl.pixiv.strings.network_diagnostic_canceled
import com.mrl.pixiv.strings.network_diagnostic_connection_mode
import com.mrl.pixiv.strings.network_diagnostic_copy_report
import com.mrl.pixiv.strings.network_diagnostic_dns
import com.mrl.pixiv.strings.network_diagnostic_dns_addresses_unknown
import com.mrl.pixiv.strings.network_diagnostic_dns_host_unknown
import com.mrl.pixiv.strings.network_diagnostic_dns_hosts_count
import com.mrl.pixiv.strings.network_diagnostic_dns_observed
import com.mrl.pixiv.strings.network_diagnostic_dns_source_unknown
import com.mrl.pixiv.strings.network_diagnostic_endpoints
import com.mrl.pixiv.strings.network_diagnostic_failed_stage
import com.mrl.pixiv.strings.network_diagnostic_image
import com.mrl.pixiv.strings.network_diagnostic_ipv6_fallback
import com.mrl.pixiv.strings.network_diagnostic_ipv6_fallback_short
import com.mrl.pixiv.strings.network_diagnostic_login
import com.mrl.pixiv.strings.network_diagnostic_not_observed
import com.mrl.pixiv.strings.network_diagnostic_passed
import com.mrl.pixiv.strings.network_diagnostic_proxy_dns
import com.mrl.pixiv.strings.network_diagnostic_proxy_dns_short
import com.mrl.pixiv.strings.network_diagnostic_ready_hint
import com.mrl.pixiv.strings.network_diagnostic_report_copied
import com.mrl.pixiv.strings.network_diagnostic_requires_login
import com.mrl.pixiv.strings.network_diagnostic_retry
import com.mrl.pixiv.strings.network_diagnostic_reused
import com.mrl.pixiv.strings.network_diagnostic_route_label
import com.mrl.pixiv.strings.network_diagnostic_settings_changed
import com.mrl.pixiv.strings.network_diagnostic_snapshot
import com.mrl.pixiv.strings.network_diagnostic_start
import com.mrl.pixiv.strings.network_diagnostic_summary_all_failed
import com.mrl.pixiv.strings.network_diagnostic_summary_all_passed
import com.mrl.pixiv.strings.network_diagnostic_summary_partial_failed
import com.mrl.pixiv.strings.network_diagnostic_summary_passed_count
import com.mrl.pixiv.strings.network_diagnostic_time
import com.mrl.pixiv.strings.network_diagnostic_title
import com.mrl.pixiv.strings.network_diagnostic_web_http_only
import com.mrl.pixiv.strings.network_diagnostic_website
import com.mrl.pixiv.strings.network_plan
import com.mrl.pixiv.strings.protocol_http
import com.mrl.pixiv.strings.protocol_socks
import com.mrl.pixiv.strings.status_completed
import com.mrl.pixiv.strings.status_failed
import com.mrl.pixiv.strings.status_running
import com.mrl.pixiv.strings.use_ech
import com.mrl.pixiv.strings.use_none
import com.mrl.pixiv.strings.use_system_proxy
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** 可展开的自检分区标识。 */
internal enum class NetworkDiagnosticSection { API, WEBSITE, LOGIN, IMAGE, DNS }

/** 自检语义色调，统一映射到 Material 3 角色色对。 */
private enum class DiagnosticTone {
    NEUTRAL,
    SUCCESS,
    INFO,
    WARNING,
    ERROR,
}

private val ChipShape = RoundedCornerShape(6.dp)
private val InsetCardShape = RoundedCornerShape(12.dp)

@Composable
fun NetworkDiagnosticScreen(
    modifier: Modifier = Modifier,
    viewModel: NetworkDiagnosticViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val preference by requireUserPreferenceFlow.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val scope = rememberCoroutineScope()
    val currentSettings = preference.networkSettings()
    val activeSettings = state.settings ?: currentSettings

    NetworkDiagnosticContent(
        state = state,
        currentSettings = currentSettings,
        expandedSections = expanded,
        onToggleSection = { section ->
            expanded = ArrayList(
                if (section.name in expanded) expanded - section.name else expanded + section.name
            )
        },
        onStart = viewModel::start,
        onCancel = viewModel::cancel,
        onCopyReport = {
            scope.launch {
                val report = formatNetworkDiagnosticReport(state, activeSettings)
                copyToClipboard(report)
                ToastUtil.safeShortToast(RStrings.network_diagnostic_report_copied)
            }
        },
        onBack = navigationManager::popBackStack,
        modifier = modifier,
    )
}

@Composable
internal fun NetworkDiagnosticContent(
    state: NetworkDiagnosticUiState,
    currentSettings: NetworkSettings,
    expandedSections: List<String>,
    onToggleSection: (NetworkDiagnosticSection) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onCopyReport: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = state.settings ?: currentSettings
    val nextTarget = NetworkDiagnosticTarget.entries.firstOrNull { it !in state.results }
    fun runFor(target: NetworkDiagnosticTarget): NetworkDiagnosticRun =
        if (state.run == NetworkDiagnosticRun.RUNNING && target != nextTarget) {
            NetworkDiagnosticRun.IDLE
        } else {
            state.run
        }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(RStrings.network_diagnostic_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                },
                actions = {
                    if (state.results.isNotEmpty()) {
                        IconButton(onClick = onCopyReport, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(RStrings.network_diagnostic_copy_report),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        SettingPageColumn(innerPadding) {
            DiagnosticOverviewCard(
                state = state,
                settings = settings,
                currentSettings = currentSettings,
                onStart = onStart,
                onCancel = onCancel,
            )

            SettingGroup(title = stringResource(RStrings.network_diagnostic_endpoints)) {
                endpointSection(
                    title = RStrings.network_diagnostic_api,
                    icon = Icons.Rounded.Cloud,
                    result = state.results[NetworkDiagnosticTarget.APP_API],
                    run = runFor(NetworkDiagnosticTarget.APP_API),
                    expanded = NetworkDiagnosticSection.API.name in expandedSections,
                    onToggle = { onToggleSection(NetworkDiagnosticSection.API) },
                )
                endpointSection(
                    title = RStrings.network_diagnostic_website,
                    icon = Icons.Rounded.Language,
                    result = state.results[NetworkDiagnosticTarget.WEB],
                    run = runFor(NetworkDiagnosticTarget.WEB),
                    expanded = NetworkDiagnosticSection.WEBSITE.name in expandedSections,
                    onToggle = { onToggleSection(NetworkDiagnosticSection.WEBSITE) },
                )
                endpointSection(
                    title = RStrings.network_diagnostic_login,
                    icon = Icons.Rounded.Lock,
                    result = state.results[NetworkDiagnosticTarget.LOGIN],
                    run = runFor(NetworkDiagnosticTarget.LOGIN),
                    expanded = NetworkDiagnosticSection.LOGIN.name in expandedSections,
                    onToggle = { onToggleSection(NetworkDiagnosticSection.LOGIN) },
                )
                endpointSection(
                    title = RStrings.network_diagnostic_image,
                    icon = Icons.Rounded.Photo,
                    result = state.results[NetworkDiagnosticTarget.IMAGE],
                    run = runFor(NetworkDiagnosticTarget.IMAGE),
                    expanded = NetworkDiagnosticSection.IMAGE.name in expandedSections,
                    onToggle = { onToggleSection(NetworkDiagnosticSection.IMAGE) },
                )
            }

            Text(
                text = stringResource(RStrings.network_diagnostic_web_http_only),
                modifier = Modifier.padding(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SettingGroup {
                dnsSection(
                    state = state,
                    expanded = NetworkDiagnosticSection.DNS.name in expandedSections,
                    onToggle = { onToggleSection(NetworkDiagnosticSection.DNS) },
                )
            }
        }
    }
}

/** 顶部总览卡：根据检测阶段展示结论概览、配置键值与操作按钮。 */
@Composable
private fun DiagnosticOverviewCard(
    state: NetworkDiagnosticUiState,
    settings: NetworkSettings,
    currentSettings: NetworkSettings,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val running = state.run == NetworkDiagnosticRun.RUNNING
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ListItemDefaults.segmentedShapes(0, 1).shape,
        color = MaterialTheme.colorScheme.groupContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DiagnosticOverviewHeader(state = state)

            DiagnosticSettingsBlock(settings = settings)

            if (settings != currentSettings) {
                DiagnosticNoticeBanner(
                    icon = Icons.Rounded.Warning,
                    text = stringResource(RStrings.network_diagnostic_settings_changed),
                    tone = DiagnosticTone.WARNING,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            if (running) {
                LinearWavyProgressIndicator(
                    progress = { state.results.size.toFloat() / NetworkDiagnosticTarget.entries.size },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = onCancel,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(RStrings.cancel))
                }
            } else {
                Button(
                    onClick = onStart,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            if (state.run == NetworkDiagnosticRun.IDLE) {
                                RStrings.network_diagnostic_start
                            } else {
                                RStrings.network_diagnostic_retry
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticOverviewHeader(
    state: NetworkDiagnosticUiState,
    modifier: Modifier = Modifier,
) {
    val totalCount = NetworkDiagnosticTarget.entries.size
    val completedResults = state.results.values
    val passedCount = completedResults.count {
        it.status == NetworkDiagnosticStatus.SUCCESS || it.status == NetworkDiagnosticStatus.REQUIRES_LOGIN
    }
    val failedCount = completedResults.count { it.status == NetworkDiagnosticStatus.FAILED }
    val totalElapsed = completedResults.sumOf { it.elapsedMillis }

    val running = state.run == NetworkDiagnosticRun.RUNNING
    val tone = when {
        running -> DiagnosticTone.INFO
        state.run == NetworkDiagnosticRun.IDLE && completedResults.isEmpty() -> DiagnosticTone.NEUTRAL
        failedCount > 0 -> DiagnosticTone.ERROR
        state.run == NetworkDiagnosticRun.CANCELED -> DiagnosticTone.NEUTRAL
        completedResults.isNotEmpty() -> DiagnosticTone.SUCCESS
        else -> DiagnosticTone.NEUTRAL
    }
    val icon = when (tone) {
        DiagnosticTone.SUCCESS -> Icons.Rounded.CheckCircle
        DiagnosticTone.ERROR -> Icons.Rounded.Error
        DiagnosticTone.WARNING -> Icons.Rounded.Info
        DiagnosticTone.INFO -> Icons.Rounded.NetworkCheck
        DiagnosticTone.NEUTRAL -> if (state.run == NetworkDiagnosticRun.CANCELED) {
            Icons.Rounded.Info
        } else {
            Icons.Rounded.NetworkCheck
        }
    }
    val title = when {
        running -> stringResource(RStrings.status_running)
        state.run == NetworkDiagnosticRun.IDLE && completedResults.isEmpty() ->
            stringResource(RStrings.network_plan)
        state.run == NetworkDiagnosticRun.CANCELED -> stringResource(RStrings.network_diagnostic_canceled)
        failedCount == totalCount -> stringResource(RStrings.network_diagnostic_summary_all_failed)
        failedCount > 0 -> stringResource(RStrings.network_diagnostic_summary_partial_failed)
        completedResults.isNotEmpty() -> stringResource(RStrings.network_diagnostic_summary_all_passed)
        else -> stringResource(RStrings.network_plan)
    }
    val subtitle = when {
        running -> stringResource(RStrings.network_diagnostic_snapshot)
        state.run == NetworkDiagnosticRun.IDLE && completedResults.isEmpty() ->
            stringResource(RStrings.network_diagnostic_ready_hint)
        completedResults.isNotEmpty() ->
            stringResource(RStrings.network_diagnostic_summary_passed_count, passedCount, totalCount)
        else -> null
    }

    val compactHeader = LocalDensity.current.fontScale >= 1.3f
    val trailingBadge: (@Composable () -> Unit)? = when {
        running -> {
            {
                DiagnosticStatusBadge(
                    text = "${completedResults.size} / $totalCount",
                    tone = DiagnosticTone.INFO,
                    tabular = true,
                )
            }
        }
        completedResults.isNotEmpty() -> {
            {
                DiagnosticChip(
                    text = stringResource(RStrings.network_diagnostic_time, totalElapsed.toString()),
                    tone = DiagnosticTone.NEUTRAL,
                    tabular = true,
                )
            }
        }
        else -> null
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (running) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.size(32.dp))
            }
        } else {
            val iconBg = if (tone == DiagnosticTone.NEUTRAL && state.run == NetworkDiagnosticRun.IDLE) {
                MaterialTheme.colorScheme.groupInset
            } else {
                tone.containerColor()
            }
            val iconFg = if (tone == DiagnosticTone.NEUTRAL && state.run == NetworkDiagnosticRun.IDLE) {
                MaterialTheme.colorScheme.primary
            } else {
                tone.contentColor()
            }
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = iconBg,
                contentColor = iconFg,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null || (compactHeader && trailingBadge != null)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.tabularNumbers,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                    if (compactHeader && trailingBadge != null) {
                        trailingBadge()
                    }
                }
            }
        }

        if (!compactHeader && trailingBadge != null) {
            trailingBadge()
        }
    }
}

/** 顶部配置区块：键值分离，避免使用 · 拼接配置项与主机名。 */
@Composable
private fun DiagnosticSettingsBlock(
    settings: NetworkSettings,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = InsetCardShape,
        color = MaterialTheme.colorScheme.groupInset,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            val stacked = maxWidth < 296.dp || LocalDensity.current.fontScale >= 1.3f
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DiagnosticConfigRow(
                    icon = Icons.Rounded.Router,
                    label = stringResource(RStrings.network_diagnostic_connection_mode),
                    stacked = stacked,
                ) {
                    ConfiguredRouteValue(settings.bypassSetting, stacked = stacked)
                }
                val imageHost = settings.imageHost.ifEmpty { IMAGE_HOST }
                DiagnosticConfigRow(
                    icon = Icons.Rounded.Photo,
                    label = stringResource(RStrings.image_source),
                    stacked = stacked || imageHost.length > 24,
                ) {
                    Text(
                        text = imageHost,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = if (stacked || imageHost.length > 24) TextAlign.Start else TextAlign.End,
                    )
                }
                val isDefaultApiProxy = settings.appApiProxyHost.isBlank() || settings.appApiProxyHost == API_HOST
                val stackApiProxy = stacked || (!isDefaultApiProxy && settings.appApiProxyHost.length > 24)
                DiagnosticConfigRow(
                    icon = Icons.Rounded.Cloud,
                    label = stringResource(RStrings.app_api_proxy_title),
                    stacked = stackApiProxy,
                ) {
                    if (isDefaultApiProxy) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(
                                space = 6.dp,
                                alignment = if (stackApiProxy) Alignment.Start else Alignment.End,
                            ),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            DiagnosticChip(
                                text = stringResource(RStrings.label_default),
                                surfaceColor = MaterialTheme.colorScheme.workCardInset,
                            )
                            Text(
                                text = API_HOST,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                        }
                    } else {
                        Text(
                            text = settings.appApiProxyHost,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = if (stackApiProxy) TextAlign.Start else TextAlign.End,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticConfigRow(
    icon: ImageVector,
    label: String,
    stacked: Boolean,
    modifier: Modifier = Modifier,
    value: @Composable () -> Unit,
) {
    if (stacked) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(Modifier.padding(start = 24.dp)) {
                value()
            }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                value()
            }
        }
    }
}

@Composable
private fun ConfiguredRouteValue(
    setting: BypassSetting,
    stacked: Boolean,
) {
    when (setting) {
        BypassSetting.System -> Text(
            text = stringResource(RStrings.use_system_proxy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = if (stacked) TextAlign.Start else TextAlign.End,
        )
        BypassSetting.Direct -> Text(
            text = stringResource(RStrings.use_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = if (stacked) TextAlign.Start else TextAlign.End,
        )
        is BypassSetting.ECH -> DiagnosticChip(
            text = stringResource(RStrings.use_ech),
            tone = DiagnosticTone.INFO,
        )
        is BypassSetting.Proxy -> {
            val protocol = stringResource(
                when (setting.proxyType) {
                    BypassSetting.Proxy.ProxyType.HTTP -> RStrings.protocol_http
                    BypassSetting.Proxy.ProxyType.SOCKS -> RStrings.protocol_socks
                }
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(
                    space = 6.dp,
                    alignment = if (stacked) Alignment.Start else Alignment.End,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DiagnosticChip(
                    text = protocol,
                    surfaceColor = MaterialTheme.colorScheme.workCardInset,
                )
                Text(
                    text = endpointLabel(setting.host, setting.port),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
    }
}

/** 端点检测行与展开后的链路时间线。 */
private fun SettingGroupScope.endpointSection(
    title: StringResource,
    icon: ImageVector,
    result: NetworkDiagnosticResult?,
    run: NetworkDiagnosticRun,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val expandable = result != null
    item {
        val tone = endpointTone(run, result)
        val badgeText = endpointBadgeLabel(run, result)
        val running = run == NetworkDiagnosticRun.RUNNING
        val durationText = result?.takeUnless { running }?.let {
            stringResource(RStrings.network_diagnostic_time, it.elapsedMillis.toString())
        }

        DiagnosticExpandableRow(
            title = stringResource(title),
            icon = icon,
            tone = tone,
            running = running,
            badgeText = badgeText,
            trailingMetric = durationText,
            expanded = expanded,
            onToggle = if (expandable) onToggle else null,
            supporting = result?.let { resolved ->
                { showMetricChip ->
                    EndpointSummaryBody(
                        result = resolved,
                        durationChip = durationText.takeIf { showMetricChip },
                    )
                }
            },
        )
    }
    if (expanded && result != null) {
        item {
            DiagnosticDetailContainer {
                EndpointDetailPanel(result = result)
            }
        }
    }
}

/** DNS 解析汇总行与按域名分组的展开详情。 */
private fun SettingGroupScope.dnsSection(
    state: NetworkDiagnosticUiState,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val expandable = state.results.isNotEmpty()
    item {
        val summaryRes = dnsSummaryRes(state)
        val running = summaryRes == RStrings.status_running
        val tone = when (summaryRes) {
            RStrings.status_running -> DiagnosticTone.INFO
            RStrings.status_failed -> DiagnosticTone.ERROR
            RStrings.network_diagnostic_dns_observed -> DiagnosticTone.SUCCESS
            else -> DiagnosticTone.NEUTRAL
        }
        val badgeRes = when (summaryRes) {
            RStrings.network_diagnostic_proxy_dns -> RStrings.network_diagnostic_proxy_dns_short
            else -> summaryRes
        }
        val resolvers = observedDnsResolvers(state)
        val hostCount = observedDnsHostCount(state)
        val hasSupporting = resolvers.isNotEmpty() || hostCount > 0 || summaryRes == RStrings.network_diagnostic_proxy_dns

        DiagnosticExpandableRow(
            title = stringResource(RStrings.network_diagnostic_dns),
            icon = Icons.Rounded.Dns,
            tone = tone,
            running = running,
            badgeText = stringResource(badgeRes),
            trailingMetric = null,
            expanded = expanded,
            onToggle = if (expandable) onToggle else null,
            supporting = if (hasSupporting) {
                { _ ->
                    if (summaryRes == RStrings.network_diagnostic_proxy_dns) {
                        Text(
                            text = stringResource(RStrings.network_diagnostic_proxy_dns),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            resolvers.forEach { resolver ->
                                DiagnosticChip(
                                    text = stringResource(resolverLabelRes(resolver)),
                                    tone = DiagnosticTone.INFO,
                                )
                            }
                            if (hostCount > 0) {
                                DiagnosticChip(
                                    text = stringResource(RStrings.network_diagnostic_dns_hosts_count, hostCount),
                                    tabular = true,
                                )
                            }
                        }
                    }
                }
            } else {
                null
            },
        )
    }
    if (expanded && expandable) {
        item {
            DiagnosticDetailContainer {
                DnsDetailPanel(results = state.results.values.toList())
            }
        }
    }
}

/** 统一的可展开分段列表行：主行突出名称、耗时与状态胶囊，副行放置结构化标签。 */
@Composable
private fun DiagnosticExpandableRow(
    title: String,
    icon: ImageVector,
    tone: DiagnosticTone,
    running: Boolean,
    badgeText: String,
    trailingMetric: String?,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
    modifier: Modifier = Modifier,
    supporting: (@Composable ColumnScope.(showMetricChip: Boolean) -> Unit)? = null,
) {
    val shapes = settingSegmentShapes()
    val colors = settingSegmentColors()
    val leading: @Composable () -> Unit = {
        if (running) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                LoadingIndicator(
                    Modifier.size(28.dp).semantics { contentDescription = badgeText },
                )
            }
        } else {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = tone.containerColor(),
                contentColor = tone.contentColor(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val showMetricInline = trailingMetric != null && !largeFont && maxWidth >= 340.dp
        val headline: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showMetricInline) {
                    Text(
                        text = trailingMetric,
                        style = MaterialTheme.typography.labelMedium.tabularNumbers,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                DiagnosticStatusBadge(text = badgeText, tone = tone)
            }
        }
        val supportingSlot: (@Composable () -> Unit)? = supporting?.let { body ->
            {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    body(!showMetricInline)
                }
            }
        }
        val trailing: (@Composable () -> Unit)? = onToggle?.let {
            {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (onToggle == null) {
            SegmentedListItem(
                leadingContent = leading,
                supportingContent = supportingSlot,
                trailingContent = trailing,
                verticalAlignment = Alignment.CenterVertically,
                shapes = shapes,
                colors = colors,
                content = headline,
            )
        } else {
            SegmentedListItem(
                onClick = onToggle,
                modifier = Modifier.semantics {
                    val toggle = {
                        onToggle()
                        true
                    }
                    if (expanded) collapse(action = toggle) else expand(action = toggle)
                },
                leadingContent = leading,
                supportingContent = supportingSlot,
                trailingContent = trailing,
                verticalAlignment = Alignment.CenterVertically,
                shapes = shapes,
                colors = colors,
                content = headline,
            )
        }
    }
}

/** 端点折叠态摘要：失败时突出原因与失败阶段，成功时用轻量标签呈现核心指标。 */
@Composable
private fun EndpointSummaryBody(
    result: NetworkDiagnosticResult,
    durationChip: String?,
) {
    if (result.status == NetworkDiagnosticStatus.FAILED) {
        val reason = result.failure?.let { stringResource(failureLabelRes(it)) }
            ?: stringResource(RStrings.status_failed)
        Text(
            text = reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val stageName = result.failureStage?.let { stringResource(stageLabelRes(it)) }
                ?: stringResource(RStrings.network_diagnostic_not_observed)
            DiagnosticChip(
                text = stringResource(RStrings.network_diagnostic_failed_stage, stageName),
                tone = DiagnosticTone.ERROR,
            )
            result.httpStatus?.let { code ->
                DiagnosticChip(
                    text = "HTTP $code",
                    tone = DiagnosticTone.ERROR,
                    monospace = true,
                )
            }
            if (durationChip != null) {
                DiagnosticChip(text = durationChip, tabular = true)
            }
            result.actualConnection()?.route?.let { route ->
                RouteSummaryChip(route = route)
            }
        }
        return
    }

    if (result.status == NetworkDiagnosticStatus.REQUIRES_LOGIN) {
        Text(
            text = stringResource(RStrings.network_diagnostic_requires_login),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (durationChip != null) {
            DiagnosticChip(text = durationChip, tabular = true)
        }
        result.httpStatus?.let { code ->
            DiagnosticChip(
                text = "HTTP $code",
                monospace = true,
            )
        }
        result.downloadedBytes?.let { bytes ->
            DiagnosticChip(
                text = formatDiagnosticBytes(bytes),
                tabular = true,
            )
        }
        result.actualConnection()?.route?.let { route ->
            RouteSummaryChip(route = route)
        }
        if (result.ipv6FailedBeforeIpv4()) {
            DiagnosticChip(
                text = stringResource(RStrings.network_diagnostic_ipv6_fallback_short),
                tone = DiagnosticTone.WARNING,
            )
        }
    }
}

/** 折叠态的路由微卡：协议与目标端点区分样式，不再用 · 拼接。 */
@Composable
private fun RouteSummaryChip(
    route: NetworkDiagnosticRoute,
    modifier: Modifier = Modifier,
) {
    val modeText = stringResource(routeModeLabelRes(route.mode))
    val peerText = route.peer?.let { endpointLabel(it, route.port) }
    Surface(
        modifier = modifier,
        shape = ChipShape,
        color = MaterialTheme.colorScheme.groupInset,
    ) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = modeText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            if (peerText != null) {
                Text(
                    text = peerText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
    }
}

/** 分段列表内的展开容器，保持与列表行一致的圆角和左右留白。 */
@Composable
private fun DiagnosticDetailContainer(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = settingSegmentShapes().shape,
        color = MaterialTheme.colorScheme.groupContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** 端点展开详情：目标域名 + 回退提醒 + 垂直阶段时间线。 */
@Composable
private fun EndpointDetailPanel(
    result: NetworkDiagnosticResult,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = result.host,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (result.ipv6FailedBeforeIpv4()) {
            DiagnosticNoticeBanner(
                icon = Icons.Rounded.Warning,
                text = stringResource(RStrings.network_diagnostic_ipv6_fallback),
                tone = DiagnosticTone.WARNING,
            )
        }
        if (result.events.isEmpty()) {
            Text(
                text = stringResource(RStrings.network_diagnostic_not_observed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                result.events.forEachIndexed { index, event ->
                    TimelineEventRow(
                        event = event,
                        targetHost = result.host,
                        isFirst = index == 0,
                        isLast = index == result.events.lastIndex,
                    )
                }
            }
        }
    }
}

/** 单条时间线节点：左侧绘制状态圆点与连接线，右侧分层展示阶段、属性标签、路由与 DNS 证据。 */
@Composable
private fun TimelineEventRow(
    event: NetworkDiagnosticEvent,
    targetHost: String,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    val dotColor = when (event.status) {
        NetworkDiagnosticEventStatus.SUCCEEDED -> MaterialTheme.colorScheme.primary
        NetworkDiagnosticEventStatus.FAILED -> MaterialTheme.colorScheme.error
        NetworkDiagnosticEventStatus.STARTED -> MaterialTheme.colorScheme.outline
    }
    val lineColor = MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val railX = if (layoutDirection == LayoutDirection.Rtl) {
                    size.width - 6.dp.toPx()
                } else {
                    6.dp.toPx()
                }
                val dotRadius = 4.dp.toPx()
                val dotCenterY = 10.dp.toPx()
                val lineStroke = 1.5.dp.toPx()
                val gap = 3.dp.toPx()
                if (!isFirst) {
                    drawLine(
                        color = lineColor,
                        start = Offset(railX, 0f),
                        end = Offset(railX, (dotCenterY - dotRadius - gap).coerceAtLeast(0f)),
                        strokeWidth = lineStroke,
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(
                    color = dotColor,
                    radius = dotRadius,
                    center = Offset(railX, dotCenterY),
                )
                if (!isLast) {
                    val lineStartY = dotCenterY + dotRadius + gap
                    if (lineStartY < size.height) {
                        drawLine(
                            color = lineColor,
                            start = Offset(railX, lineStartY),
                            end = Offset(railX, size.height),
                            strokeWidth = lineStroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
            .padding(start = 20.dp, bottom = if (isLast) 0.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 阶段名 + 状态标签 + 右对齐耗时
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(stageLabelRes(event.stage)),
                style = MaterialTheme.typography.labelLarge,
                color = if (event.status == NetworkDiagnosticEventStatus.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            if (event.status == NetworkDiagnosticEventStatus.FAILED) {
                DiagnosticChip(
                    text = stringResource(RStrings.status_failed),
                    tone = DiagnosticTone.ERROR,
                )
            }
            Box(Modifier.weight(1f))
            event.elapsedMillis?.let { elapsed ->
                Text(
                    text = stringResource(RStrings.network_diagnostic_time, elapsed.toString()),
                    style = MaterialTheme.typography.labelSmall.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 若该事件针对不同主机（如跳转或未知 DNS 主机），单独标明
        val eventHost = event.host
        val subHost = when {
            eventHost != null && eventHost != targetHost -> eventHost
            eventHost == null && event.stage == NetworkDiagnosticStage.DNS ->
                stringResource(RStrings.network_diagnostic_dns_host_unknown)
            else -> null
        }
        if (subHost != null) {
            Text(
                text = subHost,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = if (eventHost != null) FontFamily.Monospace else FontFamily.Default,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // 协议、状态码、SNI、复用连接等属性标签
        val hasAttributeChips = event.httpStatus != null ||
            event.tlsVersion != null ||
            event.sni != null ||
            event.reusedConnection == true
        if (hasAttributeChips) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                event.httpStatus?.let { code ->
                    val statusTone = if (event.status == NetworkDiagnosticEventStatus.FAILED || code >= 400) {
                        DiagnosticTone.ERROR
                    } else {
                        DiagnosticTone.NEUTRAL
                    }
                    DiagnosticChip(
                        text = "HTTP $code",
                        tone = statusTone,
                        monospace = true,
                    )
                }
                event.tlsVersion?.let { tls ->
                    DiagnosticChip(text = tls, monospace = true)
                }
                event.sni?.let { sni ->
                    val sniTone = when (sni) {
                        NetworkDiagnosticSni.ENCRYPTED -> DiagnosticTone.INFO
                        NetworkDiagnosticSni.OMITTED -> DiagnosticTone.NEUTRAL
                        NetworkDiagnosticSni.REJECTED -> DiagnosticTone.WARNING
                    }
                    DiagnosticChip(
                        text = stringResource(sniLabelRes(sni)),
                        tone = sniTone,
                    )
                }
                if (event.reusedConnection == true) {
                    DiagnosticChip(
                        text = stringResource(RStrings.network_diagnostic_reused),
                        tone = DiagnosticTone.INFO,
                    )
                }
            }
        }

        // 路由明细：前缀标签 + 协议徽章 + 等宽地址
        event.route?.let { route ->
            val routeTitleRes = if (event.stage == NetworkDiagnosticStage.CONNECT &&
                event.status == NetworkDiagnosticEventStatus.SUCCEEDED
            ) {
                RStrings.network_diagnostic_route_label
            } else {
                RStrings.network_diagnostic_attempted_route_label
            }
            val failedRoute = event.status == NetworkDiagnosticEventStatus.FAILED
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(routeTitleRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                DiagnosticChip(
                    text = stringResource(routeModeLabelRes(route.mode)),
                    tone = if (failedRoute) DiagnosticTone.ERROR else DiagnosticTone.INFO,
                )
                route.peer?.let { peer ->
                    Text(
                        text = endpointLabel(peer, route.port),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (failedRoute) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
            }
        }

        // DNS 阶段的解析来源与 IP 列表
        if (event.stage == NetworkDiagnosticStage.DNS && event.status != NetworkDiagnosticEventStatus.STARTED) {
            DnsEvidenceBlock(event = event, chipSurface = MaterialTheme.colorScheme.groupInset)
        }
    }
}

/** DNS 解析展开区：按目标域名分成独立浅色子卡，互不混淆。 */
@Composable
private fun DnsDetailPanel(
    results: List<NetworkDiagnosticResult>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        results.forEach { result ->
            DnsHostCard(result = result)
        }
    }
}

@Composable
private fun DnsHostCard(
    result: NetworkDiagnosticResult,
    modifier: Modifier = Modifier,
) {
    val dnsEvents = result.events.filter { it.stage == NetworkDiagnosticStage.DNS }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = InsetCardShape,
        color = MaterialTheme.colorScheme.groupInset,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = result.host,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val lastElapsed = dnsEvents.lastOrNull { it.elapsedMillis != null }?.elapsedMillis
                if (lastElapsed != null) {
                    Text(
                        text = stringResource(RStrings.network_diagnostic_time, lastElapsed.toString()),
                        style = MaterialTheme.typography.labelSmall.tabularNumbers,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (dnsEvents.none { it.host == result.host }) {
                val connection = result.actualConnection()
                val reason = when {
                    connection?.reusedConnection == true -> RStrings.network_diagnostic_reused
                    connection?.route?.isProxy() == true -> RStrings.network_diagnostic_proxy_dns
                    else -> RStrings.network_diagnostic_not_observed
                }
                Text(
                    text = stringResource(reason),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            dnsEvents.filter { it.status != NetworkDiagnosticEventStatus.STARTED }.forEach { event ->
                val eventHost = event.host
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (eventHost != null && eventHost != result.host) {
                        Text(
                            text = eventHost,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (eventHost == null) {
                        Text(
                            text = stringResource(RStrings.network_diagnostic_dns_host_unknown),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (event.status == NetworkDiagnosticEventStatus.FAILED) {
                        DiagnosticChip(
                            text = stringResource(RStrings.status_failed),
                            tone = DiagnosticTone.ERROR,
                        )
                    }
                    DnsEvidenceBlock(event = event, chipSurface = MaterialTheme.colorScheme.workCardInset)
                }
            }
        }
    }
}

/** DNS 解析来源与返回 IP 芯片块。 */
@Composable
private fun DnsEvidenceBlock(
    event: NetworkDiagnosticEvent,
    chipSurface: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (event.resolvers.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                event.resolvers.distinct().forEach { resolver ->
                    DiagnosticChip(
                        text = stringResource(resolverLabelRes(resolver)),
                        tone = DiagnosticTone.INFO,
                    )
                }
            }
        } else {
            Text(
                text = stringResource(RStrings.network_diagnostic_dns_source_unknown),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (event.addresses.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                event.addresses.forEach { address ->
                    DiagnosticChip(
                        text = address,
                        surfaceColor = chipSurface,
                        monospace = true,
                    )
                }
            }
        } else {
            Text(
                text = stringResource(RStrings.network_diagnostic_dns_addresses_unknown),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 胶囊状态标签。 */
@Composable
private fun DiagnosticStatusBadge(
    text: String,
    tone: DiagnosticTone,
    modifier: Modifier = Modifier,
    tabular: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = tone.containerColor(),
        contentColor = tone.contentColor(),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall.let { if (tabular) it.tabularNumbers else it },
            maxLines = 1,
        )
    }
}

/** 紧凑圆角元数据标签，用于承载 HTTP 状态码、协议、IP、耗时等技术字段。 */
@Composable
private fun DiagnosticChip(
    text: String,
    modifier: Modifier = Modifier,
    tone: DiagnosticTone = DiagnosticTone.NEUTRAL,
    surfaceColor: Color? = null,
    monospace: Boolean = false,
    tabular: Boolean = false,
) {
    val bg = surfaceColor ?: tone.containerColor()
    val fg = if (surfaceColor != null) MaterialTheme.colorScheme.onSurfaceVariant else tone.contentColor()
    val baseStyle = MaterialTheme.typography.labelSmall
    val styled = when {
        monospace -> baseStyle.copy(fontFamily = FontFamily.Monospace)
        tabular -> baseStyle.tabularNumbers
        else -> baseStyle
    }
    Surface(
        modifier = modifier,
        shape = ChipShape,
        color = bg,
        contentColor = fg,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            style = styled,
        )
    }
}

/** 带图标的语义提醒条（如设置变更、IPv6 回退）。 */
@Composable
private fun DiagnosticNoticeBanner(
    icon: ImageVector,
    text: String,
    tone: DiagnosticTone,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = InsetCardShape,
        color = tone.containerColor(),
        contentColor = tone.contentColor(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text = text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun endpointTone(
    run: NetworkDiagnosticRun,
    result: NetworkDiagnosticResult?,
): DiagnosticTone = when {
    run == NetworkDiagnosticRun.RUNNING -> DiagnosticTone.INFO
    result?.status == NetworkDiagnosticStatus.FAILED -> DiagnosticTone.ERROR
    result?.status == NetworkDiagnosticStatus.SUCCESS ||
        result?.status == NetworkDiagnosticStatus.REQUIRES_LOGIN -> DiagnosticTone.SUCCESS
    else -> DiagnosticTone.NEUTRAL
}

@Composable
private fun endpointBadgeLabel(
    run: NetworkDiagnosticRun,
    result: NetworkDiagnosticResult?,
): String = when {
    run == NetworkDiagnosticRun.RUNNING -> stringResource(RStrings.status_running)
    result == null -> stringResource(pendingLabelRes(run))
    result.status == NetworkDiagnosticStatus.SUCCESS -> stringResource(
        if (result.target == NetworkDiagnosticTarget.IMAGE) RStrings.status_completed
        else RStrings.network_diagnostic_passed
    )
    result.status == NetworkDiagnosticStatus.REQUIRES_LOGIN ->
        stringResource(RStrings.network_diagnostic_passed)
    else -> stringResource(RStrings.status_failed)
}

@Composable
private fun DiagnosticTone.containerColor(): Color = when (this) {
    DiagnosticTone.NEUTRAL -> MaterialTheme.colorScheme.groupInset
    DiagnosticTone.SUCCESS -> MaterialTheme.colorScheme.primaryContainer
    DiagnosticTone.INFO -> MaterialTheme.colorScheme.secondaryContainer
    DiagnosticTone.WARNING -> MaterialTheme.colorScheme.tertiaryContainer
    DiagnosticTone.ERROR -> MaterialTheme.colorScheme.errorContainer
}

@Composable
private fun DiagnosticTone.contentColor(): Color = when (this) {
    DiagnosticTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    DiagnosticTone.SUCCESS -> MaterialTheme.colorScheme.onPrimaryContainer
    DiagnosticTone.INFO -> MaterialTheme.colorScheme.onSecondaryContainer
    DiagnosticTone.WARNING -> MaterialTheme.colorScheme.onTertiaryContainer
    DiagnosticTone.ERROR -> MaterialTheme.colorScheme.onErrorContainer
}
