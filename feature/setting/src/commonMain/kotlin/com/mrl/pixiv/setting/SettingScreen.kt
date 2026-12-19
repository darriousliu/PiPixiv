package com.mrl.pixiv.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkWifi
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.theme.platformDynamicColorScheme
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.desktopTopAppBarScroll
import com.mrl.pixiv.common.coroutine.CancelException
import com.mrl.pixiv.common.data.setting.resolve
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.viewmodel.SideEffect
import com.mrl.pixiv.setting.account.RemoveAccountDialog
import com.mrl.pixiv.setting.appearance.labelResource
import com.mrl.pixiv.setting.components.SettingChoiceRow
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingGroupScope
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingSwitchRow
import com.mrl.pixiv.setting.components.settingDangerSegmentColors
import com.mrl.pixiv.strings.ai_translation_setting
import com.mrl.pixiv.strings.allow_open_link
import com.mrl.pixiv.strings.app_language
import com.mrl.pixiv.strings.appearance_setting
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.block_settings
import com.mrl.pixiv.strings.browsing_setting
import com.mrl.pixiv.strings.data_storage_title
import com.mrl.pixiv.strings.default_open
import com.mrl.pixiv.strings.download_settings_title
import com.mrl.pixiv.strings.export_token
import com.mrl.pixiv.strings.history_setting
import com.mrl.pixiv.strings.label_default
import com.mrl.pixiv.strings.liquid_glass_navigation
import com.mrl.pixiv.strings.liquid_glass_navigation_desc
import com.mrl.pixiv.strings.network_setting
import com.mrl.pixiv.strings.novel_reader_setting
import com.mrl.pixiv.strings.novel_reader_setting_desc
import com.mrl.pixiv.strings.privacy_setting
import com.mrl.pixiv.strings.recovery_pending_notice
import com.mrl.pixiv.strings.search_setting
import com.mrl.pixiv.strings.setting
import com.mrl.pixiv.strings.settings_section_account
import com.mrl.pixiv.strings.settings_section_app
import com.mrl.pixiv.strings.settings_section_content
import com.mrl.pixiv.strings.settings_section_general
import com.mrl.pixiv.strings.sign_out
import com.mrl.pixiv.strings.sign_out_confirmation
import com.mrl.pixiv.strings.switch_account
import com.mrl.pixiv.strings.unknown_error
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

internal const val SETTING_ROW_TAG_PREFIX = "setting_row_"

internal enum class SettingPage {
    Appearance, Network, Browsing, Search, History, Privacy, Download, NovelReader, AiTranslation, Block, AppData,
    AccountManagement,
}

/** 根据双栏右侧活跃详情分支的根路由，判定设置主目录左栏应高亮的入口项。 */
internal fun resolveSelectedSettingItem(activeDetailRoot: Destination?): SettingPage? = when (activeDetailRoot) {
    Destination.AppearanceSetting -> SettingPage.Appearance
    Destination.NovelReaderSetting -> SettingPage.NovelReader
    Destination.AccountManagement -> SettingPage.AccountManagement
    Destination.NetworkSetting,
    Destination.NetworkDiagnostic -> SettingPage.Network
    Destination.BrowsingSetting -> SettingPage.Browsing
    Destination.SearchSetting -> SettingPage.Search
    Destination.HistorySetting -> SettingPage.History
    Destination.PrivacySetting -> SettingPage.Privacy
    Destination.AiTranslationSetting,
    Destination.AiTranslationData -> SettingPage.AiTranslation
    Destination.AppData,
    is Destination.DataRecovery -> SettingPage.AppData
    Destination.FileNameFormat -> SettingPage.Download
    Destination.BlockSettings,
    Destination.BlockIllust,
    Destination.BlockNovel,
    Destination.BlockUser,
    Destination.BlockTag,
    Destination.BlockComments,
    Destination.CloudMute -> SettingPage.Block
    else -> null
}

@Composable
fun SettingScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    viewModel: SettingViewModel = koinViewModel(),
) {
    val labelDefault = stringResource(RStrings.label_default)
    val languages = remember(labelDefault) { getLanguages(labelDefault) }
    val hasPendingRecovery by viewModel.hasPendingRecovery.collectAsStateWithLifecycle()
    val userPreference by requireUserPreferenceFlow.collectAsStateWithLifecycle()
    var currentLanguage by remember(labelDefault) {
        mutableStateOf(getInitialLanguages() ?: labelDefault)
    }
    LaunchedEffect(currentLanguage, labelDefault) {
        triggerLocaleChange(currentLanguage, labelDefault)
    }
    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            if (effect is SideEffect.Error &&
                effect.throwable !is CancelException && effect.throwable !is CancellationException
            ) {
                ToastUtil.safeShortToast(RStrings.unknown_error)
            }
        }
    }
    val themeColor = userPreference.appearance.resolve(platformDynamicColorScheme(false) != null).color
    val topEntryId = navigationManager.topEntryId
    SettingContent(
        currentLanguage = currentLanguage,
        languages = languages,
        hasPendingRecovery = hasPendingRecovery,
        themeColorName = stringResource(themeColor.labelResource),
        onLanguageChange = { currentLanguage = it },
        onBack = navigationManager::popBackStack,
        onNavigate = { page ->
            when (page) {
                SettingPage.Appearance -> navigationManager.navigateToAppearanceSettingScreen()
                SettingPage.Network -> navigationManager.navigateToNetworkSettingScreen()
                SettingPage.Browsing -> navigationManager.navigateToBrowsingSettingScreen()
                SettingPage.Search -> navigationManager.navigateToSearchSettingScreen()
                SettingPage.History -> navigationManager.navigateToHistorySettingScreen()
                SettingPage.Privacy -> navigationManager.navigateToPrivacySettingScreen()
                SettingPage.Download -> navigationManager.navigateToFileNameFormatScreen()
                SettingPage.NovelReader -> navigationManager.navigateToNovelReaderSettingScreen()
                SettingPage.AiTranslation -> navigationManager.navigateToAiTranslationSettingScreen()
                SettingPage.Block -> navigationManager.navigateToBlockSettings()
                SettingPage.AppData -> navigationManager.navigateToAppDataScreen()
                SettingPage.AccountManagement -> navigationManager.navigateToAccountManagementScreen()
            }
        },
        onExportToken = { viewModel.dispatch(SettingAction.ExportToken) },
        onSignOut = { deleteLocalData ->
            if (topEntryId != null && navigationManager.topEntryId == topEntryId) {
                viewModel.logout(deleteLocalData)
            }
        },
        appLinks = { appLinkItem() },
        modifier = modifier,
        topEntryId = topEntryId,
    )
}

@Composable
internal fun SettingContent(
    currentLanguage: String,
    languages: List<Language>,
    hasPendingRecovery: Boolean,
    themeColorName: String,
    onLanguageChange: (String) -> Unit,
    onBack: () -> Unit,
    onNavigate: (SettingPage) -> Unit,
    onExportToken: () -> Unit,
    onSignOut: (Boolean) -> Unit,
    topEntryId: String?,
    modifier: Modifier = Modifier,
    selectedPage: SettingPage? = resolveSelectedSettingItem(currentPaneLayoutInfo().activeDetailRoot),
    appLinks: SettingGroupScope.() -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
) {
    // 设置页在分栏导航中可能一直可见，弹窗只属于打开时的导航位置。
    var showSignOutConfirmation by key(topEntryId) {
        rememberSaveable { mutableStateOf(false) }
    }
    if (showSignOutConfirmation) {
        RemoveAccountDialog(
            title = stringResource(RStrings.sign_out_confirmation),
            confirmLabel = stringResource(RStrings.sign_out),
            onDismissRequest = { showSignOutConfirmation = false },
            onConfirm = { deleteLocalData ->
                if (showSignOutConfirmation) {
                    showSignOutConfirmation = false
                    onSignOut(deleteLocalData)
                }
            },
        )
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text(stringResource(RStrings.setting)) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(RStrings.back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = SingleColumnWidths.Form)
                    .fillMaxSize()
                    .desktopTopAppBarScroll(scrollBehavior, listState),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = innerPadding.calculateBottomPadding() + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item("general") {
                    SettingGroup(title = stringResource(RStrings.settings_section_general)) {
                        item {
                            val selected = languages.firstOrNull { it.langTag == currentLanguage }
                            SettingChoiceRow(
                                title = stringResource(RStrings.app_language),
                                icon = Icons.Rounded.Translate,
                                selected = selected,
                                options = languages,
                                onSelectionChange = { it?.let { language -> onLanguageChange(language.langTag) } },
                                optionLabel = { it?.displayName ?: currentLanguage },
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.Appearance,
                                title = stringResource(RStrings.appearance_setting),
                                icon = Icons.Rounded.Palette,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                                supportingContent = { Text(themeColorName) },
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.Network,
                                title = stringResource(RStrings.network_setting),
                                icon = Icons.Rounded.NetworkWifi,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                            )
                        }
                        appLinks()
                    }
                }
                item("content") {
                    SettingGroup(title = stringResource(RStrings.settings_section_content)) {
                        item {
                            SettingNavigationRow(
                                page = SettingPage.Browsing,
                                title = stringResource(RStrings.browsing_setting),
                                icon = Icons.Rounded.Image,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.Search,
                                title = stringResource(RStrings.search_setting),
                                icon = Icons.Rounded.Search,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.History,
                                title = stringResource(RStrings.history_setting),
                                icon = Icons.Rounded.History,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.Privacy,
                                title = stringResource(RStrings.privacy_setting),
                                icon = Icons.Rounded.Lock,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.Block,
                                title = stringResource(RStrings.block_settings),
                                icon = Icons.Rounded.Block,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.NovelReader,
                                title = stringResource(RStrings.novel_reader_setting),
                                icon = Icons.AutoMirrored.Rounded.MenuBook,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                                supportingContent = { Text(stringResource(RStrings.novel_reader_setting_desc)) },
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.AiTranslation,
                                title = stringResource(RStrings.ai_translation_setting),
                                icon = Icons.Rounded.Translate,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                            )
                        }
                    }
                }
                item("app") {
                    SettingGroup(title = stringResource(RStrings.settings_section_app)) {
                        item {
                            SettingNavigationRow(
                                page = SettingPage.Download,
                                title = stringResource(RStrings.download_settings_title),
                                icon = Icons.Rounded.Save,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.AppData,
                                title = stringResource(RStrings.data_storage_title),
                                icon = Icons.Rounded.Storage,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                                trailingContent = if (hasPendingRecovery) {
                                    {
                                        val description = stringResource(RStrings.recovery_pending_notice)
                                        Badge(modifier = Modifier.semantics { contentDescription = description })
                                    }
                                } else null,
                            )
                        }
                    }
                }
                item("account") {
                    SettingGroup(title = stringResource(RStrings.settings_section_account)) {
                        item {
                            SettingRow(
                                title = stringResource(RStrings.export_token),
                                icon = Icons.Rounded.ImportExport,
                                onClick = rememberThrottleClick(onClick = onExportToken),
                            )
                        }
                        item {
                            SettingNavigationRow(
                                page = SettingPage.AccountManagement,
                                title = stringResource(RStrings.switch_account),
                                icon = Icons.Rounded.People,
                                selectedPage = selectedPage,
                                onNavigate = onNavigate,
                            )
                        }
                        item {
                            SettingRow(
                                title = stringResource(RStrings.sign_out),
                                icon = Icons.AutoMirrored.Rounded.Logout,
                                onClick = rememberThrottleClick { showSignOutConfirmation = true },
                                colors = settingDangerSegmentColors(),
                            )
                        }
                    }
                }
            }
            VerticalScrollbar(
                state = listState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

/** 指向二级设置页的导航行，在双栏主从态下依据当前活跃详情根路由呈现选中高亮。 */
@Composable
private fun SettingNavigationRow(
    page: SettingPage,
    title: String,
    icon: ImageVector,
    selectedPage: SettingPage?,
    onNavigate: (SettingPage) -> Unit,
    modifier: Modifier = Modifier,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    SettingRow(
        title = title,
        icon = icon,
        modifier = modifier.testTag("$SETTING_ROW_TAG_PREFIX${page.name}"),
        onClick = rememberThrottleClick { onNavigate(page) },
        supportingContent = supportingContent,
        trailingContent = trailingContent,
        selected = selectedPage == page,
    )
}

@Composable
internal fun LiquidGlassNavigationSetting(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SettingSwitchRow(
        title = stringResource(RStrings.liquid_glass_navigation),
        icon = Icons.Rounded.BlurOn,
        checked = checked,
        onCheckedChange = onCheckedChange,
        supportingText = stringResource(RStrings.liquid_glass_navigation_desc),
    )
}

@Composable
internal fun AppLinkSettingItem(onClick: () -> Unit) {
    SettingRow(
        title = stringResource(RStrings.default_open),
        icon = Icons.Rounded.AddLink,
        supportingContent = { Text(stringResource(RStrings.allow_open_link)) },
        onClick = rememberThrottleClick(onClick = onClick),
    )
}

expect fun getInitialLanguages(): String?
expect fun triggerLocaleChange(currentLanguage: String, labelDefault: String)
internal expect fun SettingGroupScope.appLinkItem()
