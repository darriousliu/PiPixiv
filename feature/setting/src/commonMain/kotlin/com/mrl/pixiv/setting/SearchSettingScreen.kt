package com.mrl.pixiv.setting

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.data.search.SearchAiType
import com.mrl.pixiv.common.data.search.SearchArtworkType
import com.mrl.pixiv.common.data.search.SearchSort
import com.mrl.pixiv.common.data.search.SearchTarget
import com.mrl.pixiv.common.data.setting.SearchFilterPreferences
import com.mrl.pixiv.common.data.setting.SearchResultDisplayMode
import com.mrl.pixiv.common.data.setting.SearchSettings
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.components.SettingChoiceRow
import com.mrl.pixiv.setting.components.SettingConnectedChoices
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingSectionTitle
import com.mrl.pixiv.setting.components.SettingSwitchRow
import com.mrl.pixiv.strings.ai_generate
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.date_asc
import com.mrl.pixiv.strings.date_desc
import com.mrl.pixiv.strings.default_search_sort
import com.mrl.pixiv.strings.default_search_target
import com.mrl.pixiv.strings.popular_desc
import com.mrl.pixiv.strings.popular_female
import com.mrl.pixiv.strings.popular_male
import com.mrl.pixiv.strings.search_content_type
import com.mrl.pixiv.strings.search_exclude_gif
import com.mrl.pixiv.strings.search_gif_only
import com.mrl.pixiv.strings.search_manga_only
import com.mrl.pixiv.strings.search_r18_only
import com.mrl.pixiv.strings.search_result_display_mode_infinite
import com.mrl.pixiv.strings.search_result_display_mode_paged
import com.mrl.pixiv.strings.search_series_only
import com.mrl.pixiv.strings.search_setting
import com.mrl.pixiv.strings.search_show_r18
import com.mrl.pixiv.strings.search_show_r18_desc
import com.mrl.pixiv.strings.search_type_all
import com.mrl.pixiv.strings.settings_section_content_filters
import com.mrl.pixiv.strings.settings_section_result_display
import com.mrl.pixiv.strings.settings_section_search_defaults
import com.mrl.pixiv.strings.tags_exact_match
import com.mrl.pixiv.strings.tags_partially_match
import com.mrl.pixiv.strings.title_and_description
import org.jetbrains.compose.resources.stringResource

private val searchTargetOptions = listOf(
    SearchTarget.PARTIAL_MATCH_FOR_TAGS,
    SearchTarget.EXACT_MATCH_FOR_TAGS,
    SearchTarget.TITLE_AND_CAPTION,
)

@Composable
fun SearchSettingScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val userPreference by requireUserPreferenceFlow.collectAsStateWithLifecycle()
    val searchSettings = userPreference.searchSettings

    SearchSettingContent(
        searchSettings = searchSettings,
        defaultShowR18 = userPreference.isR18Enabled,
        onFilterDefaultsChange = SettingRepository::updateSearchFilterDefaults,
        onDisplayModeChange = { mode ->
            SettingRepository.setSearchSettings(searchSettings.copy(searchResultDisplayMode = mode))
        },
        onBack = navigationManager::popBackStack,
        modifier = modifier,
    )
}

@Composable
internal fun SearchSettingContent(
    searchSettings: SearchSettings,
    defaultShowR18: Boolean,
    onFilterDefaultsChange: (SearchFilterPreferences.() -> SearchFilterPreferences) -> Unit,
    onDisplayModeChange: (SearchResultDisplayMode) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(RStrings.search_setting),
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
    ) { paddingValues ->
        SettingPageColumn(paddingValues) {
            SettingGroup(title = stringResource(RStrings.settings_section_search_defaults)) {
                item {
                    SettingChoiceRow(
                        title = stringResource(RStrings.default_search_target),
                        icon = Icons.Rounded.FilterAlt,
                        options = searchTargetOptions,
                        selected = searchSettings.defaultSearchTarget,
                        onSelectionChange = { target ->
                            onFilterDefaultsChange { copy(searchTarget = target) }
                        },
                        optionLabel = { it.label() },
                    )
                }
                item {
                    SettingChoiceRow(
                        title = stringResource(RStrings.default_search_sort),
                        icon = Icons.AutoMirrored.Rounded.Sort,
                        options = SearchSort.entries,
                        selected = searchSettings.defaultSearchSort,
                        onSelectionChange = { sort ->
                            onFilterDefaultsChange { copy(sort = sort) }
                        },
                        optionLabel = { it.label() },
                    )
                }
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.ai_generate),
                        icon = Icons.Rounded.AutoAwesome,
                        checked = searchSettings.defaultSearchAiType == SearchAiType.SHOW_AI,
                        onCheckedChange = { checked ->
                            onFilterDefaultsChange {
                                copy(searchAiType = if (checked) SearchAiType.SHOW_AI else SearchAiType.HIDE_AI)
                            }
                        },
                    )
                }
            }
            Column {
                SettingSectionTitle(stringResource(RStrings.settings_section_result_display))
                SettingConnectedChoices(
                    options = SearchResultDisplayMode.entries,
                    selected = searchSettings.searchResultDisplayMode,
                    onSelect = onDisplayModeChange,
                    label = { it.label() },
                )
            }
            val filter = searchSettings.defaultContentFilter
            val showR18 = filter.showR18 ?: defaultShowR18
            SettingGroup(title = stringResource(RStrings.settings_section_content_filters)) {
                item {
                    SettingChoiceRow(
                        title = stringResource(RStrings.search_content_type),
                        icon = Icons.Rounded.Collections,
                        selected = filter.artworkType,
                        options = SearchArtworkType.entries,
                        onSelectionChange = { type ->
                            onFilterDefaultsChange { copy(contentFilter = filter.copy(artworkType = type)) }
                        },
                        optionLabel = { it.label() },
                    )
                }
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.search_series_only),
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        checked = filter.seriesOnly,
                        onCheckedChange = { enabled ->
                            onFilterDefaultsChange { copy(contentFilter = filter.copy(seriesOnly = enabled)) }
                        },
                    )
                }
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.search_show_r18),
                        icon = Icons.Rounded.Visibility,
                        supportingText = stringResource(RStrings.search_show_r18_desc),
                        checked = showR18,
                        onCheckedChange = { enabled ->
                            onFilterDefaultsChange { copy(contentFilter = filter.withR18Enabled(enabled)) }
                        },
                    )
                }
                if (showR18) {
                    item {
                        SettingSwitchRow(
                            title = stringResource(RStrings.search_r18_only),
                            icon = Icons.Rounded.FilterAlt,
                            checked = filter.r18Only,
                            onCheckedChange = { enabled ->
                                onFilterDefaultsChange { copy(contentFilter = filter.copy(r18Only = enabled)) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchArtworkType.label(): String = stringResource(
    when (this) {
        SearchArtworkType.ALL -> RStrings.search_type_all
        SearchArtworkType.GIF_ONLY -> RStrings.search_gif_only
        SearchArtworkType.EXCLUDE_GIF -> RStrings.search_exclude_gif
        SearchArtworkType.MANGA_ONLY -> RStrings.search_manga_only
    },
)

@Composable
private fun SearchSort.label(): String = when (this) {
    SearchSort.DATE_DESC -> stringResource(RStrings.date_desc)
    SearchSort.DATE_ASC -> stringResource(RStrings.date_asc)
    SearchSort.POPULAR_DESC -> stringResource(RStrings.popular_desc)
    SearchSort.POPULAR_MALE_DESC -> stringResource(RStrings.popular_male)
    SearchSort.POPULAR_FEMALE_DESC -> stringResource(RStrings.popular_female)
}

@Composable
private fun SearchTarget.label(): String = when (this) {
    SearchTarget.PARTIAL_MATCH_FOR_TAGS -> stringResource(RStrings.tags_partially_match)
    SearchTarget.EXACT_MATCH_FOR_TAGS -> stringResource(RStrings.tags_exact_match)

    SearchTarget.TITLE_AND_CAPTION,
    SearchTarget.TEXT,
    SearchTarget.KEYWORD -> stringResource(RStrings.title_and_description)
}

@Composable
private fun SearchResultDisplayMode.label(): String = when (this) {
    SearchResultDisplayMode.INFINITE_SCROLL -> stringResource(RStrings.search_result_display_mode_infinite)
    SearchResultDisplayMode.PAGED -> stringResource(RStrings.search_result_display_mode_paged)
}
