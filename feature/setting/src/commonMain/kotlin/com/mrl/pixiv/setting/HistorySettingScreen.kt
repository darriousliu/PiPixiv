package com.mrl.pixiv.setting

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.ui.ListTrailingValue
import com.mrl.pixiv.common.data.setting.HistorySettings
import com.mrl.pixiv.common.repository.BrowsingHistoryRepository
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingSwitchRow
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.clear
import com.mrl.pixiv.strings.clear_local_history
import com.mrl.pixiv.strings.clear_local_history_desc
import com.mrl.pixiv.strings.enable_cloud_history
import com.mrl.pixiv.strings.enable_cloud_history_desc
import com.mrl.pixiv.strings.enable_history
import com.mrl.pixiv.strings.enable_history_desc
import com.mrl.pixiv.strings.history_auto_clean
import com.mrl.pixiv.strings.history_auto_clean_desc
import com.mrl.pixiv.strings.history_max_entries
import com.mrl.pixiv.strings.history_max_entries_desc
import com.mrl.pixiv.strings.history_setting
import com.mrl.pixiv.strings.history_unlimited
import com.mrl.pixiv.strings.history_unlimited_desc
import com.mrl.pixiv.strings.local_history_cleared
import com.mrl.pixiv.strings.setting_prefs_integer_range
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
fun HistorySettingScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    browsingHistoryRepository: BrowsingHistoryRepository = koinInject(),
) {
    val userPreference by requireUserPreferenceFlow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    HistorySettingContent(
        historySettings = userPreference.historySettings.normalized(),
        onHistorySettingsChange = SettingRepository::setHistorySettings,
        onClearLocalHistory = {
            scope.launch {
                browsingHistoryRepository.clearAllLocalHistory()
                ToastUtil.safeShortToast(RStrings.local_history_cleared)
            }
        },
        onBack = navigationManager::popBackStack,
        modifier = modifier,
    )
}

@Composable
internal fun HistorySettingContent(
    historySettings: HistorySettings,
    onHistorySettingsChange: (HistorySettings) -> Unit,
    onClearLocalHistory: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(RStrings.history_setting),
                        style = LocalTextStyle.current.copy(
                            hyphens = Hyphens.Auto,
                            lineBreak = LineBreak.Heading,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(RStrings.back))
                    }
                }
            )
        },
    ) { innerPadding ->
        SettingPageColumn(innerPadding) {
            SettingGroup {
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.enable_history),
                        icon = Icons.Rounded.History,
                        checked = historySettings.enabled,
                        onCheckedChange = { checked ->
                            onHistorySettingsChange(historySettings.copy(enabled = checked))
                        },
                        supportingText = stringResource(RStrings.enable_history_desc),
                    )
                }
                if (historySettings.enabled) {
                    item {
                        SettingSwitchRow(
                            title = stringResource(RStrings.enable_cloud_history),
                            icon = Icons.Rounded.Cloud,
                            checked = historySettings.cloudEnabled,
                            onCheckedChange = { checked ->
                                onHistorySettingsChange(historySettings.copy(cloudEnabled = checked))
                            },
                            supportingText = stringResource(RStrings.enable_cloud_history_desc),
                        )
                    }
                    item {
                        SettingSwitchRow(
                            title = stringResource(RStrings.history_auto_clean),
                            icon = Icons.Rounded.AutoDelete,
                            checked = historySettings.autoClean,
                            onCheckedChange = { checked ->
                                onHistorySettingsChange(historySettings.copy(autoClean = checked))
                            },
                            supportingText = stringResource(RStrings.history_auto_clean_desc),
                        )
                    }
                    item {
                        SettingSwitchRow(
                            title = stringResource(RStrings.history_unlimited),
                            icon = Icons.Rounded.AllInclusive,
                            checked = historySettings.unlimited,
                            onCheckedChange = { checked ->
                                onHistorySettingsChange(historySettings.copy(unlimited = checked))
                            },
                            supportingText = stringResource(RStrings.history_unlimited_desc),
                        )
                    }
                    if (!historySettings.unlimited) {
                        item {
                            HistoryLimitSetting(
                                selectedLimit = historySettings.maxEntries,
                                onLimitChange = { limit ->
                                    onHistorySettingsChange(historySettings.copy(maxEntries = limit))
                                },
                            )
                        }
                    }
                }
            }
            if (historySettings.enabled) {
                SettingGroup {
                    item {
                        SettingRow(
                            title = stringResource(RStrings.clear_local_history),
                            icon = Icons.Rounded.Delete,
                            onClick = { confirmingClear = true },
                            supportingContent = { Text(stringResource(RStrings.clear_local_history_desc)) },
                        )
                    }
                }
            }
        }
    }
    if (confirmingClear && historySettings.enabled) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text(stringResource(RStrings.clear_local_history)) },
            text = { Text(stringResource(RStrings.clear_local_history_desc)) },
            confirmButton = {
                TextButton(
                    onClick = rememberThrottleClick(onClick = {
                        confirmingClear = false
                        onClearLocalHistory()
                    }),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(stringResource(RStrings.clear))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmingClear = false },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(stringResource(RStrings.cancel))
                }
            },
        )
    }
}

@Composable
private fun HistoryLimitSetting(
    selectedLimit: Int,
    onLimitChange: (Int) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val validRange = HistorySettings.MIN_ENTRIES..HistorySettings.MAX_ENTRIES
    val title = stringResource(RStrings.history_max_entries)
    val description = stringResource(RStrings.history_max_entries_desc, validRange.first, validRange.last)
    SettingRow(
        title = title,
        icon = Icons.AutoMirrored.Rounded.ViewList,
        onClick = { editing = true },
        supportingContent = { Text(description) },
        trailingContent = { ListTrailingValue(selectedLimit.toString()) },
    )
    if (editing) {
        val invalid = stringResource(RStrings.setting_prefs_integer_range, validRange.first, validRange.last)
        SettingTextFieldDialog(
            title = title,
            initialValue = selectedLimit.toString(),
            onConfirm = {
                onLimitChange(it.toInt())
                editing = false
            },
            onDismissRequest = { editing = false },
            supportingText = description,
            keyboardType = KeyboardType.Number,
            validate = {
                val limit = it.toIntOrNull()
                if (limit != null && limit in validRange) null else invalid
            },
        )
    }
}
