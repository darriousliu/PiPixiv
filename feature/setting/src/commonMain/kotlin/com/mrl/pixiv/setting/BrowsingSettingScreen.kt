package com.mrl.pixiv.setting

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.ui.ListTrailingValue
import com.mrl.pixiv.common.data.setting.BrowsingSettings
import com.mrl.pixiv.common.data.setting.FullscreenClickPagingMode
import com.mrl.pixiv.common.data.setting.FullscreenWheelAction
import com.mrl.pixiv.common.data.setting.PictureDetailLayout
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
import com.mrl.pixiv.common.data.setting.SearchResultIllustLayout
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.isDesktop
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.setting.appearance.desktopScaleShortcutModifierLabel
import com.mrl.pixiv.setting.components.SettingChoiceGroupRow
import com.mrl.pixiv.setting.components.SettingChoiceRow
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingSwitchRow
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.strings.auto_hide_preview_controls
import com.mrl.pixiv.strings.auto_hide_preview_controls_desc
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.browsing_setting
import com.mrl.pixiv.strings.filter_long_novel_tags
import com.mrl.pixiv.strings.filter_long_novel_tags_desc
import com.mrl.pixiv.strings.fullscreen_click_paging_edge_tap
import com.mrl.pixiv.strings.fullscreen_click_paging_mode
import com.mrl.pixiv.strings.fullscreen_click_paging_mode_desc
import com.mrl.pixiv.strings.fullscreen_click_paging_mode_desktop_desc
import com.mrl.pixiv.strings.fullscreen_click_paging_mouse_buttons
import com.mrl.pixiv.strings.fullscreen_click_paging_off
import com.mrl.pixiv.strings.fullscreen_edge_tap_paging
import com.mrl.pixiv.strings.fullscreen_image_quality
import com.mrl.pixiv.strings.fullscreen_image_quality_desc
import com.mrl.pixiv.strings.fullscreen_show_arrow_buttons
import com.mrl.pixiv.strings.fullscreen_show_arrow_buttons_desc
import com.mrl.pixiv.strings.fullscreen_wheel_action
import com.mrl.pixiv.strings.fullscreen_wheel_action_desc
import com.mrl.pixiv.strings.fullscreen_wheel_action_page
import com.mrl.pixiv.strings.fullscreen_wheel_action_zoom
import com.mrl.pixiv.strings.max_novel_tag_length
import com.mrl.pixiv.strings.max_novel_tag_length_desc
import com.mrl.pixiv.strings.max_novel_tag_segments
import com.mrl.pixiv.strings.max_novel_tag_segments_desc
import com.mrl.pixiv.strings.picture_detail_layout
import com.mrl.pixiv.strings.picture_detail_layout_desc
import com.mrl.pixiv.strings.picture_detail_layout_three_pane
import com.mrl.pixiv.strings.picture_detail_layout_two_pane
import com.mrl.pixiv.strings.preview_image_quality
import com.mrl.pixiv.strings.preview_image_quality_high
import com.mrl.pixiv.strings.preview_image_quality_medium
import com.mrl.pixiv.strings.preview_image_quality_original
import com.mrl.pixiv.strings.search_result_illust_layout
import com.mrl.pixiv.strings.search_result_illust_layout_original_aspect_ratio
import com.mrl.pixiv.strings.search_result_illust_layout_square
import com.mrl.pixiv.strings.setting_prefs_integer_range
import com.mrl.pixiv.strings.settings_section_fullscreen_preview
import com.mrl.pixiv.strings.settings_section_image_preview
import com.mrl.pixiv.strings.settings_section_novel_tags
import com.mrl.pixiv.strings.settings_section_work_grid
import com.mrl.pixiv.strings.span_count_adaptive
import com.mrl.pixiv.strings.span_count_landscape
import com.mrl.pixiv.strings.span_count_portrait
import com.mrl.pixiv.strings.tap_image_to_open_full_resolution_preview
import com.mrl.pixiv.strings.tap_image_to_open_full_resolution_preview_desc
import org.jetbrains.compose.resources.stringResource

private val SpanCountOptions = listOf(2, 3, 4, -1)

@Composable
fun BrowsingSettingScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val userPreference by requireUserPreferenceFlow.collectAsStateWithLifecycle()

    BrowsingSettingContent(
        browsingSettings = userPreference.browsingSettings,
        spanCountPortrait = userPreference.spanCountPortrait,
        spanCountLandscape = userPreference.spanCountLandscape,
        onSpanCountPortraitChange = SettingRepository::setSpanCountPortrait,
        onSpanCountLandscapeChange = SettingRepository::setSpanCountLandscape,
        onBrowsingSettingsChange = SettingRepository::setBrowsingSettings,
        onBack = navigationManager::popBackStack,
        modifier = modifier,
    )
}

@Composable
internal fun BrowsingSettingContent(
    browsingSettings: BrowsingSettings,
    spanCountPortrait: Int,
    spanCountLandscape: Int,
    onSpanCountPortraitChange: (Int) -> Unit,
    onSpanCountLandscapeChange: (Int) -> Unit,
    onBrowsingSettingsChange: (BrowsingSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    isDesktop: Boolean = platform.isDesktop(),
    wheelModifierLabel: String = desktopScaleShortcutModifierLabel(),
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(RStrings.browsing_setting),
                        style = LocalTextStyle.current.copy(
                            hyphens = Hyphens.Auto,
                            lineBreak = LineBreak.Heading,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(RStrings.back))
                    }
                },
            )
        },
    ) { innerPadding ->
        SettingPageColumn(innerPadding) {
            SettingGroup(title = stringResource(RStrings.settings_section_work_grid)) {
                item {
                    SpanCountSetting(
                        title = stringResource(RStrings.span_count_portrait),
                        currentSpanCount = spanCountPortrait,
                        onSpanCountChange = onSpanCountPortraitChange,
                    )
                }
                item {
                    SpanCountSetting(
                        title = stringResource(RStrings.span_count_landscape),
                        currentSpanCount = spanCountLandscape,
                        onSpanCountChange = onSpanCountLandscapeChange,
                    )
                }
                item {
                    SettingChoiceRow(
                        title = stringResource(RStrings.search_result_illust_layout),
                        icon = Icons.Rounded.ViewModule,
                        selected = browsingSettings.searchResultIllustLayout,
                        options = SearchResultIllustLayout.entries,
                        onSelectionChange = { layout ->
                            onBrowsingSettingsChange(browsingSettings.copy(searchResultIllustLayout = layout))
                        },
                        optionLabel = { it.label() },
                    )
                }
            }
            SettingGroup(title = stringResource(RStrings.settings_section_image_preview)) {
                item {
                    SettingChoiceRow(
                        title = stringResource(RStrings.picture_detail_layout),
                        icon = Icons.Rounded.ViewModule,
                        selected = browsingSettings.pictureDetailLayout,
                        options = PictureDetailLayout.entries,
                        onSelectionChange = { layout ->
                            onBrowsingSettingsChange(browsingSettings.copy(pictureDetailLayout = layout))
                        },
                        optionLabel = { it.label() },
                        supportingText = stringResource(RStrings.picture_detail_layout_desc),
                    )
                }
                item {
                    SettingChoiceGroupRow(
                        title = stringResource(RStrings.preview_image_quality),
                        icon = Icons.Rounded.Image,
                        selected = browsingSettings.previewImageQuality,
                        options = PreviewImageQuality.entries,
                        onSelect = { quality ->
                            onBrowsingSettingsChange(browsingSettings.copy(previewImageQuality = quality))
                        },
                        label = { it.label() },
                    )
                }
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.auto_hide_preview_controls),
                        icon = Icons.Rounded.VisibilityOff,
                        checked = browsingSettings.autoHidePreviewControls,
                        supportingText = stringResource(RStrings.auto_hide_preview_controls_desc),
                        onCheckedChange = { checked ->
                            onBrowsingSettingsChange(browsingSettings.copy(autoHidePreviewControls = checked))
                        },
                    )
                }
            }
            SettingGroup(title = stringResource(RStrings.settings_section_fullscreen_preview)) {
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.tap_image_to_open_full_resolution_preview),
                        icon = Icons.Rounded.TouchApp,
                        checked = browsingSettings.tapImageToOpenFullResolutionPreview,
                        supportingText = stringResource(RStrings.tap_image_to_open_full_resolution_preview_desc),
                        onCheckedChange = { checked ->
                            onBrowsingSettingsChange(
                                browsingSettings.copy(tapImageToOpenFullResolutionPreview = checked),
                            )
                        },
                    )
                }
                if (browsingSettings.tapImageToOpenFullResolutionPreview) {
                    item {
                        SettingChoiceRow(
                            title = stringResource(RStrings.fullscreen_image_quality),
                            icon = Icons.Rounded.Photo,
                            selected = browsingSettings.fullscreenImageQuality,
                            options = PreviewImageQuality.entries,
                            onSelectionChange = { quality ->
                                onBrowsingSettingsChange(browsingSettings.copy(fullscreenImageQuality = quality))
                            },
                            optionLabel = { it.label() },
                            supportingText = stringResource(RStrings.fullscreen_image_quality_desc),
                        )
                    }
                    if (isDesktop) {
                        item {
                            SettingSwitchRow(
                                title = stringResource(RStrings.fullscreen_show_arrow_buttons),
                                icon = Icons.Rounded.ChevronRight,
                                checked = browsingSettings.fullscreenShowArrowButtons,
                                supportingText = stringResource(RStrings.fullscreen_show_arrow_buttons_desc),
                                onCheckedChange = { checked ->
                                    onBrowsingSettingsChange(
                                        browsingSettings.copy(fullscreenShowArrowButtons = checked),
                                    )
                                },
                            )
                        }
                        item {
                            SettingChoiceRow(
                                title = stringResource(RStrings.fullscreen_click_paging_mode),
                                icon = Icons.Rounded.TouchApp,
                                selected = browsingSettings.fullscreenClickPagingMode,
                                options = FullscreenClickPagingMode.entries,
                                onSelectionChange = { mode ->
                                    onBrowsingSettingsChange(browsingSettings.copy(fullscreenClickPagingMode = mode))
                                },
                                optionLabel = { it.label() },
                                supportingText = stringResource(RStrings.fullscreen_click_paging_mode_desktop_desc),
                            )
                        }
                        item {
                            SettingChoiceRow(
                                title = stringResource(RStrings.fullscreen_wheel_action),
                                icon = Icons.Rounded.ImportExport,
                                selected = browsingSettings.fullscreenWheelAction,
                                options = FullscreenWheelAction.entries,
                                onSelectionChange = { action ->
                                    onBrowsingSettingsChange(browsingSettings.copy(fullscreenWheelAction = action))
                                },
                                optionLabel = { it.label() },
                                supportingText = stringResource(
                                    RStrings.fullscreen_wheel_action_desc,
                                    wheelModifierLabel,
                                ),
                            )
                        }
                    } else {
                        item {
                            SettingSwitchRow(
                                title = stringResource(RStrings.fullscreen_edge_tap_paging),
                                icon = Icons.Rounded.TouchApp,
                                checked = browsingSettings.fullscreenClickPagingMode == FullscreenClickPagingMode.EDGE_TAP,
                                supportingText = stringResource(RStrings.fullscreen_click_paging_mode_desc),
                                onCheckedChange = { enabled ->
                                    onBrowsingSettingsChange(
                                        browsingSettings.copy(
                                            fullscreenClickPagingMode = if (enabled) {
                                                FullscreenClickPagingMode.EDGE_TAP
                                            } else {
                                                FullscreenClickPagingMode.OFF
                                            },
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }
            SettingGroup(title = stringResource(RStrings.settings_section_novel_tags)) {
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.filter_long_novel_tags),
                        icon = Icons.Rounded.FilterAlt,
                        checked = browsingSettings.filterLongNovelTags,
                        supportingText = stringResource(RStrings.filter_long_novel_tags_desc),
                        onCheckedChange = { checked ->
                            onBrowsingSettingsChange(browsingSettings.copy(filterLongNovelTags = checked))
                        },
                    )
                }
                if (browsingSettings.filterLongNovelTags) {
                    item {
                        NovelTagLimitSetting(
                            title = stringResource(RStrings.max_novel_tag_length),
                            description = stringResource(RStrings.max_novel_tag_length_desc),
                            value = browsingSettings.maxNovelTagLength,
                            onValueChange = { value ->
                                onBrowsingSettingsChange(browsingSettings.copy(maxNovelTagLength = value))
                            },
                        )
                    }
                    item {
                        NovelTagLimitSetting(
                            title = stringResource(RStrings.max_novel_tag_segments),
                            description = stringResource(RStrings.max_novel_tag_segments_desc),
                            value = browsingSettings.maxNovelTagSegments,
                            onValueChange = { value ->
                                onBrowsingSettingsChange(browsingSettings.copy(maxNovelTagSegments = value))
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpanCountSetting(
    title: String,
    currentSpanCount: Int,
    onSpanCountChange: (Int) -> Unit,
) {
    SettingChoiceRow(
        title = title,
        icon = Icons.Rounded.ViewModule,
        selected = currentSpanCount,
        options = SpanCountOptions,
        onSelectionChange = onSpanCountChange,
        optionLabel = { count ->
            when (count) {
                2, 3, 4 -> count.toString()
                else -> stringResource(RStrings.span_count_adaptive)
            }
        },
    )
}

@Composable
private fun NovelTagLimitSetting(
    title: String,
    description: String,
    value: Int,
    onValueChange: (Int) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val validRange = BrowsingSettings.MIN_NOVEL_TAG_LIMIT..BrowsingSettings.MAX_NOVEL_TAG_LIMIT
    SettingRow(
        title = title,
        icon = Icons.Rounded.Tag,
        onClick = { editing = true },
        supportingContent = { Text(description) },
        trailingContent = { ListTrailingValue(value.toString()) },
    )
    if (editing) {
        val range = stringResource(RStrings.setting_prefs_integer_range, validRange.first, validRange.last)
        SettingTextFieldDialog(
            title = title,
            initialValue = value.toString(),
            onConfirm = {
                onValueChange(it.toInt())
                editing = false
            },
            onDismissRequest = { editing = false },
            supportingText = "$description\n$range",
            keyboardType = KeyboardType.Number,
            validate = {
                val limit = it.toIntOrNull()
                if (limit != null && limit in validRange) null else range
            },
        )
    }
}

@Composable
private fun SearchResultIllustLayout.label(): String = when (this) {
    SearchResultIllustLayout.SQUARE ->
        stringResource(RStrings.search_result_illust_layout_square)

    SearchResultIllustLayout.ORIGINAL_ASPECT_RATIO ->
        stringResource(RStrings.search_result_illust_layout_original_aspect_ratio)
}

@Composable
private fun PictureDetailLayout.label(): String = when (this) {
    PictureDetailLayout.TWO_PANE -> stringResource(RStrings.picture_detail_layout_two_pane)
    PictureDetailLayout.THREE_PANE -> stringResource(RStrings.picture_detail_layout_three_pane)
}

@Composable
private fun PreviewImageQuality.label(): String = when (this) {
    PreviewImageQuality.MEDIUM -> stringResource(RStrings.preview_image_quality_medium)
    PreviewImageQuality.HIGH -> stringResource(RStrings.preview_image_quality_high)
    PreviewImageQuality.ORIGINAL -> stringResource(RStrings.preview_image_quality_original)
}

@Composable
private fun FullscreenClickPagingMode.label(): String = when (this) {
    FullscreenClickPagingMode.OFF -> stringResource(RStrings.fullscreen_click_paging_off)
    FullscreenClickPagingMode.EDGE_TAP -> stringResource(RStrings.fullscreen_click_paging_edge_tap)
    FullscreenClickPagingMode.MOUSE_BUTTONS -> stringResource(RStrings.fullscreen_click_paging_mouse_buttons)
}

@Composable
private fun FullscreenWheelAction.label(): String = when (this) {
    FullscreenWheelAction.ZOOM -> stringResource(RStrings.fullscreen_wheel_action_zoom)
    FullscreenWheelAction.PAGE -> stringResource(RStrings.fullscreen_wheel_action_page)
}
