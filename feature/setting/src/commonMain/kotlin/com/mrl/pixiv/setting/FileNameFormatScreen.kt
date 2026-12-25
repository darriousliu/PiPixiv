package com.mrl.pixiv.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.data.setting.UserPreference
import com.mrl.pixiv.common.data.setting.normalizeMaxConcurrentDownloads
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.util.formatFileName
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingPreset
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingSliderRow
import com.mrl.pixiv.setting.components.SettingSwitchRow
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.setting.components.settingSegmentShapes
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.download_max_concurrent_desc
import com.mrl.pixiv.strings.download_max_concurrent_title
import com.mrl.pixiv.strings.download_settings_title
import com.mrl.pixiv.strings.download_single_folder_by_user_desc
import com.mrl.pixiv.strings.download_single_folder_by_user_title
import com.mrl.pixiv.strings.file_name_format_preview
import com.mrl.pixiv.strings.file_name_format_reset
import com.mrl.pixiv.strings.file_name_format_title
import com.mrl.pixiv.strings.legend_illust_id
import com.mrl.pixiv.strings.legend_index
import com.mrl.pixiv.strings.legend_template
import com.mrl.pixiv.strings.legend_title
import com.mrl.pixiv.strings.legend_user_id
import com.mrl.pixiv.strings.legend_user_name
import com.mrl.pixiv.strings.setting_prefs_required
import org.jetbrains.compose.resources.stringResource

@Composable
fun FileNameFormatScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager()
) {
    val userPreference by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle()

    FileNameFormatContent(
        format = userPreference.fileNameFormat,
        downloadSubFolderByUser = userPreference.downloadSubFolderByUser,
        maxConcurrentDownloads = userPreference.maxConcurrentDownloads,
        onFolderByUserChange = SettingRepository::setDownloadSubFolderByUser,
        onMaxConcurrentDownloadsChange = SettingRepository::setMaxConcurrentDownloads,
        onBack = navigationManager::popBackStack,
        onFormatChange = SettingRepository::setFileNameFormat,
        modifier = modifier,
    )
}

@Composable
internal fun FileNameFormatContent(
    format: String,
    downloadSubFolderByUser: Boolean,
    maxConcurrentDownloads: Int,
    onFolderByUserChange: (Boolean) -> Unit,
    onMaxConcurrentDownloadsChange: (Int) -> Unit,
    onBack: () -> Unit,
    onFormatChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val normalizedConcurrentDownloads = normalizeMaxConcurrentDownloads(maxConcurrentDownloads)
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(RStrings.download_settings_title),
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
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                },
            )
        }
    ) { innerPadding ->
        SettingPageColumn(innerPadding) {
            SettingGroup {
                item {
                    SettingSliderRow(
                        title = stringResource(RStrings.download_max_concurrent_title),
                        icon = Icons.Rounded.Download,
                        value = normalizedConcurrentDownloads,
                        valueRange = UserPreference.MIN_CONCURRENT_DOWNLOADS..UserPreference.MAX_CONCURRENT_DOWNLOADS,
                        onValueChange = onMaxConcurrentDownloadsChange,
                        supportingText = stringResource(RStrings.download_max_concurrent_desc),
                    )
                }
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.download_single_folder_by_user_title),
                        icon = Icons.Rounded.Folder,
                        checked = downloadSubFolderByUser,
                        onCheckedChange = onFolderByUserChange,
                        supportingText = stringResource(RStrings.download_single_folder_by_user_desc),
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.file_name_format_title),
                        icon = Icons.Rounded.TextFields,
                        onClick = { editing = true },
                        supportingContent = { Text(format) },
                    )
                }
            }
            SettingGroup(title = stringResource(RStrings.legend_template)) {
                item { FileNameTemplateLegend() }
            }
        }
    }
    if (editing) {
        val presets = (fileNameTokens.map { it.first } + "_").map { token ->
            SettingPreset(label = token, value = token, insert = true)
        }
        val required = stringResource(RStrings.setting_prefs_required)
        val previewFormat = stringResource(RStrings.file_name_format_preview)
        val exampleTitle = stringResource(RStrings.legend_title)
        val exampleUserName = stringResource(RStrings.legend_user_name)
        SettingTextFieldDialog(
            title = stringResource(RStrings.file_name_format_title),
            initialValue = format,
            onConfirm = {
                onFormatChange(it)
                editing = false
            },
            onDismissRequest = { editing = false },
            presets = presets,
            presetTitle = null,
            preview = { template ->
                val fileName = formatFileName(
                    template = template,
                    illustId = 12345678L,
                    title = exampleTitle,
                    userId = 1234567L,
                    userName = exampleUserName,
                    index = 0,
                )
                previewFormat.replace($$"%1$s", "$fileName.jpg")
            },
            extraContent = { setText ->
                TextButton(
                    onClick = { setText(UserPreference.DEFAULT_FILE_NAME_FORMAT) },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(stringResource(RStrings.file_name_format_reset))
                }
            },
            validate = { if (it.isBlank()) required else null },
        )
    }
}

@Composable
private fun FileNameTemplateLegend() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = settingSegmentShapes().shape,
        color = MaterialTheme.colorScheme.groupContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            fileNameTokens.forEach { [token, meaning] ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        text = token,
                        modifier = Modifier.weight(0.45f),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(meaning),
                        modifier = Modifier.weight(0.55f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private val fileNameTokens = listOf(
    UserPreference.TEMPLATE_ILLUST_ID to RStrings.legend_illust_id,
    UserPreference.TEMPLATE_INDEX to RStrings.legend_index,
    UserPreference.TEMPLATE_TITLE to RStrings.legend_title,
    UserPreference.TEMPLATE_USER_ID to RStrings.legend_user_id,
    UserPreference.TEMPLATE_USER_NAME to RStrings.legend_user_name,
)
