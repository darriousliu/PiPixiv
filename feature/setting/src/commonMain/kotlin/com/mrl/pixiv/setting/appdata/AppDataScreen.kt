package com.mrl.pixiv.setting.appdata

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.repository.AiTranslationDataSnapshot
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.adaptiveFileSize1
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.settingDangerSegmentColors
import com.mrl.pixiv.strings.ai_translation_data_storage_entry_empty
import com.mrl.pixiv.strings.ai_translation_data_storage_entry_summary
import com.mrl.pixiv.strings.ai_translation_data_storage_entry_summary_manga
import com.mrl.pixiv.strings.ai_translation_data_storage_entry_summary_mixed
import com.mrl.pixiv.strings.ai_translation_data_title
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.clear_cache
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.data_storage_title
import com.mrl.pixiv.strings.export_data
import com.mrl.pixiv.strings.history_import_user_mismatch_desc
import com.mrl.pixiv.strings.history_import_user_mismatch_title
import com.mrl.pixiv.strings.import_data
import com.mrl.pixiv.strings.recovery_pending_notice
import com.mrl.pixiv.strings.recovery_title
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

@Composable
fun AppDataScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    viewModel: AppDataViewModel = koinViewModel(),
) {
    val state = viewModel.asState()
    val hasPendingRecovery by viewModel.hasPendingRecovery.collectAsStateWithLifecycle()
    val historyImportRequest by viewModel.historyImportRequest.collectAsStateWithLifecycle()
    val translationDataSnapshot by viewModel.translationDataSnapshot.collectAsStateWithLifecycle()

    val exportLauncher = rememberFileSaverLauncher(
        dialogSettings = FileKitDialogSettings.createDefault()
    ) { file ->
        file?.let { viewModel.exportData(it) }
    }

    val importLauncher = rememberFilePickerLauncher(
        type = FileKitType.File(extensions = listOf("zip"))
    ) { file ->
        file?.let { viewModel.importData(it) }
    }

    AppDataContent(
        cacheSize = viewModel.cacheDirSize,
        onExport = {
            val fileName = "pixiv_data_backup_${
                Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                    .format(LocalDateTime.Formats.ISO)
            }"
            exportLauncher.launch(suggestedName = fileName, defaultExtension = "zip")
        },
        onImport = { importLauncher.launch() },
        onClearCache = viewModel::clearCache,
        onOpenTranslationData = navigationManager::navigateToAiTranslationDataScreen,
        onBack = navigationManager::popBackStack,
        modifier = modifier,
        translationDataSnapshot = translationDataSnapshot,
        onRecover = if (hasPendingRecovery) {
            { navigationManager.navigate(Destination.DataRecovery()) }
        } else {
            null
        },
    ) {
        MigrationCard(
            state = state,
            migrateData = viewModel::migrateData,
            viewModel = viewModel,
        )
    }

    historyImportRequest?.let { request ->
        AlertDialog(
            onDismissRequest = { viewModel.onHistoryImportConfirm(request.requestId, false) },
            title = {
                Text(text = stringResource(RStrings.history_import_user_mismatch_title))
            },
            text = {
                Text(
                    text = stringResource(
                        RStrings.history_import_user_mismatch_desc,
                        request.currentUserId,
                        request.importUserId
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.onHistoryImportConfirm(request.requestId, true) },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(stringResource(RStrings.confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.onHistoryImportConfirm(request.requestId, false) },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(stringResource(RStrings.cancel))
                }
            }
        )
    }
}

@Composable
internal fun AppDataContent(
    cacheSize: String,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onClearCache: () -> Unit,
    onOpenTranslationData: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    translationDataSnapshot: AiTranslationDataSnapshot = AiTranslationDataSnapshot(),
    onRecover: (() -> Unit)? = null,
    migrationContent: @Composable () -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = { AppDataTopAppBar(onBack = onBack) },
    ) { paddingValues ->
        SettingPageColumn(paddingValues) {
            if (onRecover != null) {
                SettingGroup {
                    item {
                        SettingRow(
                            title = stringResource(RStrings.recovery_title),
                            icon = Icons.Rounded.Warning,
                            supportingContent = { Text(stringResource(RStrings.recovery_pending_notice)) },
                            onClick = onRecover,
                        )
                    }
                }
            }
            migrationContent()
            SettingGroup {
                item {
                    SettingRow(
                        title = stringResource(RStrings.export_data),
                        icon = Icons.Rounded.Upload,
                        onClick = onExport,
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.import_data),
                        icon = Icons.Rounded.Download,
                        onClick = onImport,
                    )
                }
            }
            SettingGroup {
                item {
                    val novelCount = translationDataSnapshot.translations.translationCount
                    val mangaPages = translationDataSnapshot.mangaTranslations.pageCount
                    val totalSize = translationDataSnapshot.totalTranslationBytes.adaptiveFileSize1()
                    val translationSummary = when {
                        novelCount > 0 && mangaPages > 0 -> stringResource(
                            RStrings.ai_translation_data_storage_entry_summary_mixed,
                            novelCount,
                            mangaPages,
                            totalSize,
                        )

                        mangaPages > 0 -> stringResource(
                            RStrings.ai_translation_data_storage_entry_summary_manga,
                            mangaPages,
                            totalSize,
                        )

                        novelCount > 0 -> stringResource(
                            RStrings.ai_translation_data_storage_entry_summary,
                            novelCount,
                            totalSize,
                        )

                        else -> stringResource(RStrings.ai_translation_data_storage_entry_empty)
                    }
                    SettingRow(
                        title = stringResource(RStrings.ai_translation_data_title),
                        icon = Icons.Rounded.Translate,
                        onClick = rememberThrottleClick(onClick = onOpenTranslationData),
                        supportingContent = { Text(translationSummary) },
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.clear_cache, cacheSize),
                        icon = Icons.Rounded.Delete,
                        onClick = rememberThrottleClick(onClick = onClearCache),
                        colors = settingDangerSegmentColors(),
                    )
                }
            }
        }
    }
}

@Composable
expect fun MigrationCard(
    state: AppDataState,
    migrateData: () -> Unit,
    viewModel: AppDataViewModel,
)

@Composable
internal fun AppDataTopAppBar(onBack: () -> Unit) {
    TopAppBar(
        title = {
            Text(text = stringResource(RStrings.data_storage_title))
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
}
