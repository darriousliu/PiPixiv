package com.mrl.pixiv.setting.applog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import co.touchlab.kermit.Severity
import com.mrl.pixiv.common.analytics.FLAVOR
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.PillFilterChip
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.logs.AppLogEntry
import com.mrl.pixiv.common.logs.AppLogHeader
import com.mrl.pixiv.common.logs.AppLogSnapshot
import com.mrl.pixiv.common.logs.AppLogStore
import com.mrl.pixiv.common.logs.formatCopiedLogs
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.DeviceInfo
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ShareUtil
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.copyToClipboard
import com.mrl.pixiv.common.util.isDesktop
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.setting.components.SettingSectionTitle
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.strings.all
import com.mrl.pixiv.strings.app_logs
import com.mrl.pixiv.strings.app_logs_clear
import com.mrl.pixiv.strings.app_logs_clear_confirmation
import com.mrl.pixiv.strings.app_logs_collapse
import com.mrl.pixiv.strings.app_logs_copied
import com.mrl.pixiv.strings.app_logs_copy_all
import com.mrl.pixiv.strings.app_logs_current
import com.mrl.pixiv.strings.app_logs_empty
import com.mrl.pixiv.strings.app_logs_errors
import com.mrl.pixiv.strings.app_logs_expand
import com.mrl.pixiv.strings.app_logs_export_failed
import com.mrl.pixiv.strings.app_logs_local_notice
import com.mrl.pixiv.strings.app_logs_omitted
import com.mrl.pixiv.strings.app_logs_previous
import com.mrl.pixiv.strings.app_logs_unknown_device
import com.mrl.pixiv.strings.app_logs_warnings
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.clear
import com.mrl.pixiv.strings.copy_to_clipboard
import com.mrl.pixiv.strings.more
import com.mrl.pixiv.strings.share
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
fun AppLogScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val logs = AppLogStore.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    fun exportLogs(entries: List<AppLogEntry>, share: Boolean) {
        scope.launch { exportAppLogs(entries, share) }
    }

    AppLogContent(
        snapshot = logs.value,
        onBack = navigationManager::popBackStack,
        onCopyAll = {
            val snapshot = logs.value
            exportLogs(snapshot.previous + snapshot.current, share = false)
        },
        onShare = {
            val snapshot = logs.value
            exportLogs(snapshot.previous + snapshot.current, share = true)
        },
        onClear = { AppLogStore.clear() },
        onCopyEntry = { exportLogs(listOf(it), share = false) },
        modifier = modifier,
    )
}

suspend fun exportAppLogs(entries: List<AppLogEntry>, share: Boolean = true) {
    if (entries.isEmpty()) return
    try {
        val device = DeviceInfo.appLogDetails()
        val header = AppLogHeader(
            appVersion = AppUtil.versionName,
            appBuild = AppUtil.versionCode.toString(),
            flavor = FLAVOR,
            platform = device.platform,
            osVersion = device.osVersion,
            deviceModel = device.model ?: getString(RStrings.app_logs_unknown_device),
        )
        val omitted = getString(RStrings.app_logs_omitted)
        val text = withContext(Dispatchers.Default) {
            val shareable = entries.map { entry ->
                if (entry.tag == "StartupMigration" && entry.message.startsWith("MigrationTiming ")) {
                    entry.copy(message = entry.message.replace(migrationAvailableSpace, "\"availableBytes\":null"))
                } else {
                    entry
                }
            }
            formatCopiedLogs(header, shareable) { count -> omitted.replace($$"%1$d", count.toString()) }
        }
        if (share) ShareUtil.shareText(text) else copyToClipboard(text)
        if (!share || platform.isDesktop()) {
            ToastUtil.safeShortToast(RStrings.app_logs_copied)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        ToastUtil.safeShortToast(RStrings.app_logs_export_failed)
    }
}

private val migrationAvailableSpace = Regex(""""availableBytes":\d+""")

internal const val APP_LOG_TOP_BAR_TAG = "app_log_top_bar"
internal const val APP_LOG_ROW_TAG_PREFIX = "app_log_row_"
internal val AppLogMaxWidth = 760.dp

private enum class AppLogFilter(val label: StringResource, val minimum: Severity) {
    All(RStrings.all, Severity.Info),
    Warnings(RStrings.app_logs_warnings, Severity.Warn),
    Errors(RStrings.app_logs_errors, Severity.Error),
}

@Composable
internal fun AppLogContent(
    snapshot: AppLogSnapshot,
    onBack: () -> Unit,
    onCopyAll: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
    onCopyEntry: (AppLogEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    var filterName by rememberSaveable { mutableStateOf(AppLogFilter.All.name) }
    val filter = AppLogFilter.valueOf(filterName)
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val hasLogs = snapshot.current.isNotEmpty() || snapshot.previous.isNotEmpty()
    val current = remember(snapshot.current, filter) {
        snapshot.current.asReversed().filter { it.level >= filter.minimum }
    }
    val previous = remember(snapshot.previous, filter) {
        snapshot.previous.asReversed().filter { it.level >= filter.minimum }
    }
    val listState = rememberLazyListState()

    Scaffold(
        modifier = modifier,
        topBar = {
            BoxWithConstraints {
                val compactActions = maxWidth < 360.dp ||
                    (maxWidth < 480.dp && LocalDensity.current.fontScale >= 1.25f)
                TopAppBar(
                    title = {
                        Text(stringResource(RStrings.app_logs), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    modifier = Modifier.testTag(APP_LOG_TOP_BAR_TAG),
                    navigationIcon = {
                        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(RStrings.back))
                        }
                    },
                    actions = {
                        AppLogActions(
                            compact = compactActions,
                            enabled = hasLogs,
                            onCopyAll = onCopyAll,
                            onShare = onShare,
                            onClear = { confirmClear = true },
                        )
                    },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                item(key = "privacy", contentType = "notice") {
                    Box(modifier = Modifier.centeredColumnWidth(AppLogMaxWidth)) {
                        Text(
                            text = stringResource(RStrings.app_logs_local_notice),
                            modifier = Modifier.padding(horizontal = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item(key = "filters", contentType = "filters") {
                    Box(modifier = Modifier.centeredColumnWidth(AppLogMaxWidth)) {
                        FlowRow(
                            modifier = Modifier.selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AppLogFilter.entries.forEach { option ->
                                PillFilterChip(
                                    selected = filter == option,
                                    onClick = { filterName = option.name },
                                    label = stringResource(option.label),
                                )
                            }
                        }
                    }
                }
                if (current.isEmpty() && previous.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        Box(modifier = Modifier.centeredColumnWidth(AppLogMaxWidth)) {
                            ContentEmptyState(message = stringResource(RStrings.app_logs_empty))
                        }
                    }
                } else {
                    appLogGroup(current, "current", RStrings.app_logs_current, onCopyEntry)
                    appLogGroup(previous, "previous", RStrings.app_logs_previous, onCopyEntry)
                }
            }
            VerticalScrollbar(
                state = listState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(RStrings.app_logs_clear)) },
            text = { Text(stringResource(RStrings.app_logs_clear_confirmation)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClear()
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) { Text(stringResource(RStrings.clear)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmClear = false },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) { Text(stringResource(RStrings.cancel)) }
            },
        )
    }
}

private data class AppLogAction(
    val label: StringResource,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

@Composable
private fun AppLogActions(
    compact: Boolean,
    enabled: Boolean,
    onCopyAll: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
) {
    val actions = listOf(
        AppLogAction(RStrings.app_logs_copy_all, Icons.Rounded.ContentCopy, onCopyAll),
        AppLogAction(RStrings.share, Icons.Rounded.Share, onShare),
    )
    val clearAction = AppLogAction(RStrings.app_logs_clear, Icons.Rounded.Delete, onClear)
    if (compact) {
        var expanded by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { expanded = true }, enabled = enabled, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.MoreVert, stringResource(RStrings.more))
            }
            DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 2)) {
                    actions.forEachIndexed { index, action ->
                        DropdownMenuItem(
                            text = { Text(stringResource(action.label)) },
                            leadingIcon = { Icon(action.icon, contentDescription = null) },
                            shape = MenuDefaults.itemShape(index, actions.size).shape,
                            onClick = {
                                expanded = false
                                action.onClick()
                            },
                        )
                    }
                }
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 2)) {
                    DropdownMenuItem(
                        text = { Text(stringResource(clearAction.label)) },
                        leadingIcon = { Icon(clearAction.icon, contentDescription = null) },
                        shape = MenuDefaults.itemShape(0, 1).shape,
                        onClick = {
                            expanded = false
                            clearAction.onClick()
                        },
                    )
                }
            }
        }
    } else {
        for ((label, icon, onClick) in actions + clearAction) {
            IconButton(onClick = onClick, enabled = enabled, shapes = IconButtonDefaults.shapes()) {
                Icon(icon, stringResource(label))
            }
        }
    }
}

private fun LazyListScope.appLogGroup(
    entries: List<AppLogEntry>,
    group: String,
    title: StringResource,
    onCopyEntry: (AppLogEntry) -> Unit,
) {
    if (entries.isEmpty()) return
    item(key = group, contentType = "group") {
        Box(modifier = Modifier.centeredColumnWidth(AppLogMaxWidth)) {
            SettingSectionTitle(stringResource(title))
        }
    }
    itemsIndexed(entries, key = { _, entry -> "$group-${entry.id}" }, contentType = { _, _ -> "entry" }) { index, entry ->
        var expanded by rememberSaveable { mutableStateOf(false) }
        Box(modifier = Modifier.centeredColumnWidth(AppLogMaxWidth)) {
            AppLogRow(
                entry = entry,
                expanded = expanded,
                onToggle = { expanded = !expanded },
                onCopy = { onCopyEntry(entry) },
                index = index,
                count = entries.size,
                modifier = Modifier.testTag("$APP_LOG_ROW_TAG_PREFIX$group-$index"),
            )
        }
    }
}

@Composable
private fun AppLogRow(
    entry: AppLogEntry,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
) {
    val hasStackTrace = !entry.stackTrace.isNullOrEmpty()
    val levelColor = when (entry.level) {
        Severity.Assert, Severity.Error -> MaterialTheme.colorScheme.error
        Severity.Warn -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val toggleLabel = if (hasStackTrace) {
        stringResource(if (expanded) RStrings.app_logs_collapse else RStrings.app_logs_expand)
    } else {
        null
    }
    SegmentedListItem(
        onClick = { if (hasStackTrace) onToggle() },
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                if (toggleLabel != null) onClick(label = toggleLabel, action = null)
            },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = settingSegmentColors(),
        onLongClick = onCopy,
        onLongClickLabel = stringResource(RStrings.copy_to_clipboard),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(entry.level.name.take(1), style = MaterialTheme.typography.labelMedium, color = levelColor)
                    Text(
                        text = entry.timestamp.replace(displayTimestampFormat, "$1 $2 $3"),
                        style = MaterialTheme.typography.labelMedium.tabularNumbers,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(entry.tag, style = MaterialTheme.typography.labelMedium)
                }
                if (hasStackTrace) {
                    Icon(
                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(20.dp),
                    )
                }
            }
            Text(entry.message, style = MaterialTheme.typography.bodyMedium)
            if (expanded && hasStackTrace) {
                Text(
                    text = entry.stackTrace.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val displayTimestampFormat = Regex("""^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2}:\d{2})(?:\.\d+)?(Z|[+-].+)$""")
