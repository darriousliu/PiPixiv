package com.mrl.pixiv.setting.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.data.translation.LocalModelInstallState
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import com.mrl.pixiv.common.data.translation.LocalModelSpec
import com.mrl.pixiv.common.icons.rounded.Storage
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.adaptiveFileSize1
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.strings.local_models_action_cancel
import com.mrl.pixiv.strings.local_models_action_delete
import com.mrl.pixiv.strings.local_models_action_download
import com.mrl.pixiv.strings.local_models_action_import
import com.mrl.pixiv.strings.local_models_confirm_delete
import com.mrl.pixiv.strings.local_models_group_title
import com.mrl.pixiv.strings.local_models_release_sources
import com.mrl.pixiv.strings.local_models_runtime_label
import com.mrl.pixiv.strings.local_models_status_failed
import com.mrl.pixiv.strings.local_models_status_incompatible
import com.mrl.pixiv.strings.local_models_status_installed
import com.mrl.pixiv.strings.local_models_status_not_installed
import com.mrl.pixiv.strings.local_models_status_unavailable
import com.mrl.pixiv.strings.local_models_status_verifying
import com.mrl.pixiv.strings.local_models_usage
import org.jetbrains.compose.resources.stringResource
import com.mrl.pixiv.common.icons.Icons as ProjectIcons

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
    var pendingDelete by rememberSaveable { mutableStateOf<String?>(null) }
    SettingGroup(modifier = modifier, title = stringResource(RStrings.local_models_group_title)) {
        item {
            SettingRow(
                title = stringResource(
                    RStrings.local_models_runtime_label,
                    runtime.runtimeDisplayName,
                    runtime.runtimeVersion,
                ),
                icon = ProjectIcons.Rounded.Storage,
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(RStrings.local_models_usage))
                        if (catalog.any { it.vocabulary != null }) {
                            Text(stringResource(RStrings.local_models_release_sources))
                        }
                    }
                },
            )
        }
        catalog.forEach { spec ->
            item {
                val state = states[spec.id] ?: LocalModelInstallState.NotInstalled
                val system = spec.runtimeFormat == LocalModelRuntimeFormat.SYSTEM_NATIVE
                val canInstall = state == LocalModelInstallState.NotInstalled || state is LocalModelInstallState.Failed
                SettingRow(
                    title = spec.displayName,
                    icon = Icons.Rounded.Translate,
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!system && canInstall) Text(spec.fileName)
                            Text(
                                text = modelStatus(spec, state),
                                color = if (state is LocalModelInstallState.Failed) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            if (state is LocalModelInstallState.Downloading) {
                                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                            }
                            if (!system) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    when {
                                        canInstall -> {
                                            if (spec.primaryUrl.isNotEmpty()) {
                                                TextButton(onClick = { onDownload(spec.id) }) {
                                                    Text(stringResource(RStrings.local_models_action_download))
                                                }
                                            }
                                            TextButton(onClick = { onImport(spec.id) }) {
                                                Text(stringResource(RStrings.local_models_action_import))
                                            }
                                        }

                                        state is LocalModelInstallState.Downloading ->
                                            TextButton(onClick = { onCancel(spec.id) }) {
                                                Text(stringResource(RStrings.local_models_action_cancel))
                                            }

                                        state is LocalModelInstallState.Installed ->
                                            TextButton(onClick = { pendingDelete = spec.id }) {
                                                Text(stringResource(RStrings.local_models_action_delete))
                                            }
                                    }
                                }
                            }
                        }
                    },
                )
            }
        }
    }

    catalog.firstOrNull { it.id == pendingDelete }?.let { spec ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(RStrings.local_models_confirm_delete, spec.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    onDelete(spec.id)
                }) {
                    Text(stringResource(RStrings.local_models_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(RStrings.local_models_action_cancel))
                }
            },
        )
    }
}

@Composable
private fun modelStatus(spec: LocalModelSpec, state: LocalModelInstallState): String {
    val status = when (state) {
        LocalModelInstallState.Unavailable -> stringResource(RStrings.local_models_status_unavailable)
        LocalModelInstallState.NotInstalled -> stringResource(RStrings.local_models_status_not_installed)
        is LocalModelInstallState.Downloading ->
            return "${state.bytesRead.adaptiveFileSize1()} / ${state.totalBytes.adaptiveFileSize1()}"
        LocalModelInstallState.Verifying -> stringResource(RStrings.local_models_status_verifying)
        is LocalModelInstallState.Installed -> stringResource(RStrings.local_models_status_installed)
        is LocalModelInstallState.IncompatibleRuntime ->
            stringResource(RStrings.local_models_status_incompatible, state.requiredVersion)
        is LocalModelInstallState.Failed -> return stringResource(RStrings.local_models_status_failed)
    }
    if (spec.runtimeFormat == LocalModelRuntimeFormat.SYSTEM_NATIVE) return status
    return listOf(spec.sizeBytes.adaptiveFileSize1(), spec.license, status).joinToString(" · ")
}
