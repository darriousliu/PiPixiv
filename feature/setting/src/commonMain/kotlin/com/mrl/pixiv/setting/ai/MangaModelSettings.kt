@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.mrl.pixiv.setting.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ListTrailingMeta
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.data.translation.LocalModelInstallState
import com.mrl.pixiv.common.data.translation.LocalModelKind
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import com.mrl.pixiv.common.data.translation.LocalModelSpec
import com.mrl.pixiv.common.repository.model.MangaRecognitionBackendStatus
import com.mrl.pixiv.common.repository.model.resolveMangaRecognitionBackendStatus
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.adaptiveFileSize1
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.setting.components.settingSegmentShapes
import com.mrl.pixiv.strings.local_models_action_cancel
import com.mrl.pixiv.strings.local_models_action_delete
import com.mrl.pixiv.strings.local_models_action_download
import com.mrl.pixiv.strings.local_models_action_import
import com.mrl.pixiv.strings.local_models_active_dedicated
import com.mrl.pixiv.strings.local_models_active_verifying
import com.mrl.pixiv.strings.local_models_active_vision
import com.mrl.pixiv.strings.local_models_active_vision_missing_model
import com.mrl.pixiv.strings.local_models_confirm_delete
import com.mrl.pixiv.strings.local_models_detail_file
import com.mrl.pixiv.strings.local_models_detail_license
import com.mrl.pixiv.strings.local_models_detail_runtime
import com.mrl.pixiv.strings.local_models_detail_size
import com.mrl.pixiv.strings.local_models_detail_variant
import com.mrl.pixiv.strings.local_models_group_title
import com.mrl.pixiv.strings.local_models_release_sources
import com.mrl.pixiv.strings.local_models_status_active
import com.mrl.pixiv.strings.local_models_status_downloading
import com.mrl.pixiv.strings.local_models_status_failed
import com.mrl.pixiv.strings.local_models_status_incompatible
import com.mrl.pixiv.strings.local_models_status_installed
import com.mrl.pixiv.strings.local_models_status_not_installed
import com.mrl.pixiv.strings.local_models_status_standby
import com.mrl.pixiv.strings.local_models_status_unavailable
import com.mrl.pixiv.strings.local_models_status_verifying
import com.mrl.pixiv.strings.local_models_system_builtin
import com.mrl.pixiv.strings.local_models_system_vision_desc
import com.mrl.pixiv.strings.local_models_tap_for_details_hint
import com.mrl.pixiv.strings.local_models_usage
import com.mrl.pixiv.strings.retry
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * 漫画识别模型设置区块。
 *
 * 列表行仅保留单一高频主操作（一键下载、重试或取消）与清晰状态提示；
 * 离线导入、删除及完整技术元信息收纳到点按行后弹出的底部面板中，避免在列表项内堆叠多组按钮。
 */
@Composable
internal fun MangaModelSettings(
    runtime: LocalModelRuntimeInfo,
    catalog: List<LocalModelSpec>,
    states: Map<String, LocalModelInstallState>,
    onDownload: (String) -> Unit,
    onImport: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var inspectingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by rememberSaveable { mutableStateOf<String?>(null) }
    val hasDownloadableModels = catalog.any { it.runtimeFormat != LocalModelRuntimeFormat.SYSTEM_NATIVE }
    val backendStatus = resolveMangaRecognitionBackendStatus(runtime, states)
    val runtimeSummary = when (backendStatus) {
        MangaRecognitionBackendStatus.DedicatedModelsActive ->
            stringResource(RStrings.local_models_active_dedicated)

        MangaRecognitionBackendStatus.VerifyingDedicatedModels ->
            stringResource(RStrings.local_models_active_verifying)

        is MangaRecognitionBackendStatus.SystemVisionActive -> {
            val missingName = backendStatus.missingDedicatedModelId?.let { missingId ->
                catalog.firstOrNull { it.id == missingId }?.displayName
            }
            if (missingName != null) {
                stringResource(RStrings.local_models_active_vision_missing_model, missingName)
            } else {
                stringResource(RStrings.local_models_active_vision)
            }
        }

        is MangaRecognitionBackendStatus.Unavailable ->
            stringResource(RStrings.local_models_usage)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        SettingGroup(title = stringResource(RStrings.local_models_group_title)) {
            item {
                SettingRow(
                    title = runtime.runtimeDisplayName,
                    icon = Icons.Rounded.Storage,
                    supportingContent = { Text(runtimeSummary) },
                    trailingContent = {
                        MetaPill(
                            text = "v${runtime.runtimeVersion}",
                            containerColor = MaterialTheme.colorScheme.groupInset,
                        )
                    },
                )
            }
            catalog.forEach { spec ->
                item {
                    val state = states[spec.id] ?: LocalModelInstallState.NotInstalled
                    MangaModelRow(
                        spec = spec,
                        state = state,
                        backendStatus = backendStatus,
                        onInspect = { inspectingId = spec.id },
                        onDownload = { onDownload(spec.id) },
                        onImport = { onImport(spec.id) },
                        onCancel = { onCancel(spec.id) },
                    )
                }
            }
        }

        if (hasDownloadableModels) {
            val tapHint = stringResource(RStrings.local_models_tap_for_details_hint)
            val sourcesNote = if (catalog.any { it.vocabulary != null }) {
                stringResource(RStrings.local_models_release_sources)
            } else {
                null
            }
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = tapHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (sourcesNote != null) {
                    Text(
                        text = sourcesNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    catalog.firstOrNull { it.id == inspectingId }?.let { spec ->
        val state = states[spec.id] ?: LocalModelInstallState.NotInstalled
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        val scope = rememberCoroutineScope()
        fun dismissSheet() {
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                if (!sheetState.isVisible) inspectingId = null
            }
        }
        ModalBottomSheet(
            onDismissRequest = { inspectingId = null },
            sheetState = sheetState,
        ) {
            MangaModelDetailSheetContent(
                runtime = runtime,
                spec = spec,
                state = state,
                onDownload = {
                    onDownload(spec.id)
                    dismissSheet()
                },
                onImport = {
                    onImport(spec.id)
                    dismissSheet()
                },
                onCancel = {
                    onCancel(spec.id)
                    dismissSheet()
                },
                onRequestDelete = { pendingDelete = spec.id },
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        }
    }

    catalog.firstOrNull { it.id == pendingDelete }?.let { spec ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(RStrings.local_models_confirm_delete, spec.displayName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        inspectingId = null
                        onDelete(spec.id)
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(
                        text = stringResource(RStrings.local_models_action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDelete = null },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(stringResource(RStrings.local_models_action_cancel))
                }
            },
        )
    }
}

@Composable
private fun MangaModelRow(
    spec: LocalModelSpec,
    state: LocalModelInstallState,
    backendStatus: MangaRecognitionBackendStatus,
    onInspect: () -> Unit,
    onDownload: () -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val system = spec.runtimeFormat == LocalModelRuntimeFormat.SYSTEM_NATIVE
    val shapes = settingSegmentShapes()
    val colors = settingSegmentColors()

    val leading: @Composable () -> Unit = {
        val tint = when {
            system && backendStatus is MangaRecognitionBackendStatus.DedicatedModelsActive ->
                MaterialTheme.colorScheme.onSurfaceVariant

            state is LocalModelInstallState.Installed -> MaterialTheme.colorScheme.primary
            state is LocalModelInstallState.Failed -> MaterialTheme.colorScheme.error
            else -> LocalContentColor.current
        }
        Icon(
            imageVector = modelLeadingIcon(spec),
            contentDescription = null,
            tint = tint,
        )
    }

    val supporting: @Composable () -> Unit = {
        MangaModelRowSupporting(
            spec = spec,
            state = state,
            system = system,
            backendStatus = backendStatus,
        )
    }

    val trailing: (@Composable () -> Unit)? = mangaModelRowTrailing(
        spec = spec,
        state = state,
        system = system,
        onDownload = onDownload,
        onImport = onImport,
        onCancel = onCancel,
    )

    if (system) {
        SegmentedListItem(
            modifier = modifier,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            verticalAlignment = Alignment.CenterVertically,
            shapes = shapes,
            colors = colors,
            content = { Text(spec.displayName) },
        )
    } else {
        SegmentedListItem(
            onClick = onInspect,
            modifier = modifier,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            verticalAlignment = Alignment.CenterVertically,
            shapes = shapes,
            colors = colors,
            content = { Text(spec.displayName) },
        )
    }
}

@Composable
private fun MangaModelRowSupporting(
    spec: LocalModelSpec,
    state: LocalModelInstallState,
    system: Boolean,
    backendStatus: MangaRecognitionBackendStatus,
) {
    when (state) {
        is LocalModelInstallState.Downloading -> {
            Column(
                modifier = Modifier.padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DownloadingProgressHeader(state = state)
                LinearWavyProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        is LocalModelInstallState.Installed -> {
            if (system) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(RStrings.local_models_system_vision_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (spec.variant.isNotEmpty()) {
                            ModelSpecBadge(spec.variant)
                        }
                        if (backendStatus is MangaRecognitionBackendStatus.DedicatedModelsActive) {
                            Text(
                                text = stringResource(RStrings.local_models_status_standby),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            ModelStatusLine(
                                icon = Icons.Rounded.CheckCircle,
                                text = stringResource(
                                    if (backendStatus is MangaRecognitionBackendStatus.SystemVisionActive) {
                                        RStrings.local_models_status_active
                                    } else {
                                        RStrings.local_models_status_installed
                                    },
                                ),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (spec.variant.isNotEmpty()) {
                        ModelSpecBadge(spec.variant)
                    }
                    ModelStatusLine(
                        icon = Icons.Rounded.CheckCircle,
                        text = stringResource(RStrings.local_models_status_installed),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        LocalModelInstallState.NotInstalled -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!system) ModelMetaLine(spec)
                Text(
                    text = stringResource(RStrings.local_models_status_not_installed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        LocalModelInstallState.Verifying -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!system) ModelMetaLine(spec)
                Text(
                    text = stringResource(RStrings.local_models_status_verifying),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        is LocalModelInstallState.Failed -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!system) ModelMetaLine(spec)
                Text(
                    text = stringResource(RStrings.local_models_status_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        LocalModelInstallState.Unavailable -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!system) ModelMetaLine(spec)
                Text(
                    text = stringResource(RStrings.local_models_status_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        is LocalModelInstallState.IncompatibleRuntime -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!system) ModelMetaLine(spec)
                ModelStatusLine(
                    icon = Icons.Rounded.Warning,
                    text = stringResource(RStrings.local_models_status_incompatible, state.requiredVersion),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun mangaModelRowTrailing(
    spec: LocalModelSpec,
    state: LocalModelInstallState,
    system: Boolean,
    onDownload: () -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
): (@Composable () -> Unit)? = when {
    system -> {
        {
            MetaPill(
                text = stringResource(RStrings.local_models_system_builtin),
                containerColor = MaterialTheme.colorScheme.groupInset,
            )
        }
    }

    state == LocalModelInstallState.NotInstalled -> {
        {
            if (spec.primaryUrl.isNotEmpty()) {
                FilledTonalIconButton(onClick = onDownload, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = stringResource(RStrings.local_models_action_download),
                    )
                }
            } else {
                FilledTonalIconButton(onClick = onImport, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = stringResource(RStrings.local_models_action_import),
                    )
                }
            }
        }
    }

    state is LocalModelInstallState.Failed -> {
        {
            if (spec.primaryUrl.isNotEmpty()) {
                FilledTonalIconButton(onClick = onDownload, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(RStrings.retry),
                    )
                }
            } else {
                FilledTonalIconButton(onClick = onImport, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = stringResource(RStrings.local_models_action_import),
                    )
                }
            }
        }
    }

    state is LocalModelInstallState.Downloading -> {
        {
            IconButton(onClick = onCancel, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(RStrings.local_models_action_cancel),
                )
            }
        }
    }

    state == LocalModelInstallState.Verifying -> {
        {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator(modifier = Modifier.size(28.dp))
            }
        }
    }

    state is LocalModelInstallState.Installed -> {
        val displaySize = state.sizeBytes.takeIf { it > 0L } ?: spec.sizeBytes
        if (displaySize > 0L) {
            { ListTrailingMeta(displaySize.adaptiveFileSize1()) }
        } else {
            null
        }
    }

    else -> null
}

/**
 * 单个模型的详情与管理面板内容，供 [ModalBottomSheet] 与预览共用。
 *
 * 将技术元信息（规格、大小、协议、文件名、运行环境）以键值分行呈现，
 * 并按安装状态给出主次分明的操作按钮（下载 / 导入模型包 / 取消 / 删除）。
 */
@Composable
internal fun MangaModelDetailSheetContent(
    runtime: LocalModelRuntimeInfo,
    spec: LocalModelSpec,
    state: LocalModelInstallState,
    onDownload: () -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canInstall = state == LocalModelInstallState.NotInstalled || state is LocalModelInstallState.Failed
    val displaySize = when {
        state is LocalModelInstallState.Installed && state.sizeBytes > 0L -> state.sizeBytes
        spec.sizeBytes > 0L -> spec.sizeBytes
        else -> 0L
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = spec.displayName,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ModelStateChip(state = state)
        }

        if (state is LocalModelInstallState.Downloading) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DownloadingProgressHeader(state = state)
                    LinearWavyProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (state is LocalModelInstallState.Failed) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(RStrings.local_models_status_failed),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (state is LocalModelInstallState.IncompatibleRuntime) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(RStrings.local_models_status_incompatible, state.requiredVersion),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        ModelSpecInfoCard(
            runtime = runtime,
            spec = spec,
            displaySize = displaySize,
        )

        if (state !is LocalModelInstallState.Installed && (spec.vocabulary != null || spec.primaryUrl.isNotEmpty())) {
            Text(
                text = stringResource(RStrings.local_models_release_sources),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                canInstall -> {
                    if (spec.primaryUrl.isNotEmpty()) {
                        val isRetry = state is LocalModelInstallState.Failed
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = if (isRetry) Icons.Rounded.Refresh else Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(
                                stringResource(
                                    if (isRetry) RStrings.retry else RStrings.local_models_action_download,
                                )
                            )
                        }
                        OutlinedButton(
                            onClick = onImport,
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(stringResource(RStrings.local_models_action_import))
                        }
                    } else {
                        Button(
                            onClick = onImport,
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(stringResource(RStrings.local_models_action_import))
                        }
                    }
                }

                state is LocalModelInstallState.Downloading -> {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(stringResource(RStrings.local_models_action_cancel))
                    }
                }

                state is LocalModelInstallState.Installed -> {
                    Button(
                        onClick = onRequestDelete,
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(stringResource(RStrings.local_models_action_delete))
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelSpecInfoCard(
    runtime: LocalModelRuntimeInfo,
    spec: LocalModelSpec,
    displaySize: Long,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            val narrow = maxWidth < 280.dp || LocalDensity.current.fontScale >= 1.3f
            val entries = buildList<Pair<String, @Composable (Boolean) -> Unit>> {
                if (spec.variant.isNotEmpty()) {
                    add(
                        stringResource(RStrings.local_models_detail_variant) to { stacked ->
                            Text(
                                text = spec.variant,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = if (stacked) TextAlign.Start else TextAlign.End,
                            )
                        }
                    )
                }
                if (displaySize > 0L) {
                    add(
                        stringResource(RStrings.local_models_detail_size) to { stacked ->
                            Text(
                                text = displaySize.adaptiveFileSize1(),
                                style = MaterialTheme.typography.bodyMedium.tabularNumbers,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = if (stacked) TextAlign.Start else TextAlign.End,
                            )
                        }
                    )
                }
                if (spec.license.isNotEmpty()) {
                    add(
                        stringResource(RStrings.local_models_detail_license) to { stacked ->
                            Text(
                                text = spec.license,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = if (stacked) TextAlign.Start else TextAlign.End,
                            )
                        }
                    )
                }
                if (spec.fileName.isNotEmpty()) {
                    add(
                        stringResource(RStrings.local_models_detail_file) to { stacked ->
                            Text(
                                text = spec.fileName,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = if (stacked) TextAlign.Start else TextAlign.End,
                            )
                        }
                    )
                }
                add(
                    stringResource(RStrings.local_models_detail_runtime) to { stacked ->
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(
                                space = 6.dp,
                                alignment = if (stacked) Alignment.Start else Alignment.End,
                            ),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = runtime.runtimeDisplayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            MetaPill(
                                text = "v${runtime.runtimeVersion}",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                        }
                    }
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                entries.forEachIndexed { index, [label, value] ->
                    val stackRow = narrow || (label == stringResource(RStrings.local_models_detail_file) && spec.fileName.length > 22)
                    ModelKeyValueRow(
                        label = label,
                        stacked = stackRow,
                        value = { value(stackRow) },
                    )
                    if (index < entries.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelKeyValueRow(
    label: String,
    stacked: Boolean,
    value: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (stacked) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            value()
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterEnd,
            ) {
                value()
            }
        }
    }
}

@Composable
private fun ModelStateChip(
    state: LocalModelInstallState,
    modifier: Modifier = Modifier,
) {
    val containerColor: Color
    val contentColor: Color
    val icon: ImageVector?
    val text: String
    when (state) {
        is LocalModelInstallState.Installed -> {
            containerColor = MaterialTheme.colorScheme.primaryContainer
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            icon = Icons.Rounded.CheckCircle
            text = stringResource(RStrings.local_models_status_installed)
        }

        is LocalModelInstallState.Downloading -> {
            containerColor = MaterialTheme.colorScheme.secondaryContainer
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            icon = Icons.Rounded.Download
            text = stringResource(RStrings.local_models_status_downloading)
        }

        LocalModelInstallState.Verifying -> {
            containerColor = MaterialTheme.colorScheme.secondaryContainer
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            icon = null
            text = stringResource(RStrings.local_models_status_verifying)
        }

        is LocalModelInstallState.Failed,
        is LocalModelInstallState.IncompatibleRuntime -> return

        LocalModelInstallState.NotInstalled -> {
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            icon = null
            text = stringResource(RStrings.local_models_status_not_installed)
        }

        LocalModelInstallState.Unavailable -> {
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            icon = null
            text = stringResource(RStrings.local_models_status_unavailable)
        }
    }

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state == LocalModelInstallState.Verifying) {
                LoadingIndicator(modifier = Modifier.size(14.dp), color = contentColor)
            } else if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(14.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DownloadingProgressHeader(
    state: LocalModelInstallState.Downloading,
    modifier: Modifier = Modifier,
) {
    val percent = (state.progress * 100f).roundToInt().coerceIn(0, 100)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${state.bytesRead.adaptiveFileSize1()} / ${state.totalBytes.adaptiveFileSize1()}",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall.tabularNumbers,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "$percent%",
            style = MaterialTheme.typography.labelMedium.tabularNumbers,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ModelMetaLine(
    spec: LocalModelSpec,
    modifier: Modifier = Modifier,
) {
    if (spec.variant.isEmpty() && spec.sizeBytes <= 0L) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (spec.variant.isNotEmpty()) {
            ModelSpecBadge(spec.variant)
        }
        if (spec.sizeBytes > 0L) {
            Text(
                text = spec.sizeBytes.adaptiveFileSize1(),
                style = MaterialTheme.typography.bodySmall.tabularNumbers,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ModelSpecBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    MetaPill(
        text = text,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.groupInset,
    )
}

@Composable
private fun ModelStatusLine(
    icon: ImageVector,
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = tint,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = tint,
        )
    }
}

private fun modelLeadingIcon(spec: LocalModelSpec): ImageVector = when {
    spec.runtimeFormat == LocalModelRuntimeFormat.SYSTEM_NATIVE -> Icons.Rounded.AutoAwesome
    spec.kind == LocalModelKind.MANGA_DETECTOR -> Icons.Rounded.ViewModule
    else -> Icons.Rounded.TextFields
}
