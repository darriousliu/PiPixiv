package com.mrl.pixiv.novel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.ui.novel.NovelMetadataContent
import com.mrl.pixiv.common.compose.ui.novel.NovelReaderAppearanceControls
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.setting.NovelReaderSettings

/** 宽屏阅读器右侧停靠侧边栏宽度，与全屏看图漫画译文侧栏保持一致。 */
internal val NovelReaderSidePanelWidth = 360.dp

internal const val NOVEL_SIDE_PANEL_TAG = "novel_reader_side_panel"
internal const val NOVEL_SIDE_PANEL_TOC_TAG = "novel_side_panel_toc"
internal const val NOVEL_SIDE_PANEL_TYPOGRAPHY_TAG = "novel_side_panel_typography"
internal const val NOVEL_SIDE_PANEL_INFO_TAG = "novel_side_panel_info"
internal const val NOVEL_SIDE_PANEL_COMMENTS_TAG = "novel_side_panel_comments"
internal const val NOVEL_COMPACT_SHEET_TAG = "novel_reader_compact_sheet"

/** 小说阅读器右侧停靠侧栏（及窄屏对应弹层）的面板类型。 */
internal enum class NovelReaderSidePanelTab {
    Toc,
    Typography,
    Info,
    Comments,
}

/**
 * 响应点击目录 / 排版 / 作品信息 / 评论入口后的面板状态迁移：
 * - 宽屏（>= 840dp）：点击已激活项收起侧栏，点击其他项原地切换；
 * - 窄屏（< 840dp）：目录/排版/作品信息打开底部弹层，评论走独立路由跳转（返回 null）。
 */
internal fun resolveNovelPanelAfterToggle(
    current: NovelReaderSidePanelTab?,
    target: NovelReaderSidePanelTab,
    isExpandedWidth: Boolean,
): NovelReaderSidePanelTab? = when {
    !isExpandedWidth && target == NovelReaderSidePanelTab.Comments -> null
    isExpandedWidth && current == target -> null
    else -> target
}

/**
 * 当窗口从宽屏拖窄到 `< 840dp` 时平滑衔接面板状态：
 * - 目录 / 排版 / 作品信息无缝保留并转由底部弹层展示；
 * - 评论在窄屏下走独立页面路由，自动收起侧栏态避免状态残留或锁死控制栏。
 */
internal fun coerceNovelPanelForWidth(
    current: NovelReaderSidePanelTab?,
    isExpandedWidth: Boolean,
): NovelReaderSidePanelTab? =
    if (!isExpandedWidth && current == NovelReaderSidePanelTab.Comments) null else current

/**
 * 宽屏（>= 840dp）小说阅读器右侧停靠侧边栏：
 * - 复用真实目录、排版、作品信息与评论组件；
 * - 为侧栏子树注入精确的 360dp 窗格宽度，确保内嵌小说系列列表与评论流按真实栏宽布局。
 */
@Composable
internal fun NovelReaderDockedSidePanel(
    activePanel: NovelReaderSidePanelTab?,
    novel: Novel,
    chapters: List<NovelChapterAnchor>,
    activeChapterIndex: Int?,
    markerPage: Int?,
    tocOpenSeriesTab: Boolean,
    readerSettings: NovelReaderSettings,
    appColorScheme: ColorScheme,
    translatedTitle: String?,
    translatedCaption: String?,
    topBarInsets: WindowInsets,
    bottomInsetPadding: Dp,
    onClose: () -> Unit,
    onInNovelChapterClick: (NovelChapterAnchor) -> Unit,
    onSeriesChapterClick: (Long) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onJumpToMarkerPage: (Int) -> Unit,
    onSettingsChange: (NovelReaderSettings) -> Unit,
    onResetTypographyDefaults: () -> Unit,
    onMetadataSeriesClick: (Long) -> Unit,
    onMetadataTagClick: (String) -> Unit,
    onMetadataCaptionLinkClick: (String) -> Unit,
    onMetadataCommentClick: () -> Unit,
    modifier: Modifier = Modifier,
    commentPanel: (@Composable (novelId: Long, topBarWindowInsets: WindowInsets, onClose: () -> Unit) -> Unit)? = null,
    tocSeriesContent: (@Composable (Modifier) -> Unit)? = null,
) {
    val motionScheme = MaterialTheme.motionScheme
    var lastDisplayedPanel by remember { mutableStateOf(activePanel) }
    if (activePanel != null) {
        lastDisplayedPanel = activePanel
    }

    val outerPaneInfo = currentPaneLayoutInfo()
    val sidePaneInfo = remember(outerPaneInfo) {
        outerPaneInfo
            .withSizeProvider { DpSize(NovelReaderSidePanelWidth, outerPaneInfo.size.height) }
            .copy(role = PaneRole.Detail, isSplit = false)
    }

    AnimatedVisibility(
        visible = activePanel != null,
        modifier = modifier,
        enter = expandHorizontally(
            animationSpec = motionScheme.defaultSpatialSpec(),
            expandFrom = Alignment.Start,
        ) + fadeIn(motionScheme.fastEffectsSpec()),
        exit = shrinkHorizontally(
            animationSpec = motionScheme.defaultSpatialSpec(),
            shrinkTowards = Alignment.Start,
        ) + fadeOut(motionScheme.fastEffectsSpec()),
        label = "novel_reader_docked_side_panel",
    ) {
        val displayed = activePanel ?: lastDisplayedPanel ?: return@AnimatedVisibility
        CompositionLocalProvider(LocalPaneLayoutInfo provides sidePaneInfo) {
            Row(
                modifier = Modifier
                    .width(NovelReaderSidePanelWidth)
                    .fillMaxHeight()
                    .testTag(NOVEL_SIDE_PANEL_TAG),
            ) {
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val panelTopInsets = topBarInsets.only(WindowInsetsSides.Top)
                when (displayed) {
                    NovelReaderSidePanelTab.Toc -> {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag(NOVEL_SIDE_PANEL_TOC_TAG),
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            NovelTocContent(
                                chapters = chapters,
                                activeChapterIndex = activeChapterIndex,
                                seriesId = novel.series.id?.takeIf { it > 0L },
                                currentNovelId = novel.id,
                                markerPage = markerPage,
                                onInNovelChapterClick = onInNovelChapterClick,
                                onSeriesChapterClick = onSeriesChapterClick,
                                onAuthorClick = onAuthorClick,
                                onJumpToMarkerPage = onJumpToMarkerPage,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(panelTopInsets)
                                    .padding(top = 8.dp, bottom = bottomInsetPadding),
                                initialShowSeriesTab = tocOpenSeriesTab,
                                onClose = onClose,
                                seriesContent = tocSeriesContent,
                            )
                        }
                    }

                    NovelReaderSidePanelTab.Typography -> {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag(NOVEL_SIDE_PANEL_TYPOGRAPHY_TAG),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            NovelReaderAppearanceControls(
                                settings = readerSettings,
                                onSettingsChange = onSettingsChange,
                                onResetDefaults = onResetTypographyDefaults,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(panelTopInsets)
                                    .verticalScroll(rememberScrollState())
                                    .padding(
                                        start = 16.dp,
                                        top = 12.dp,
                                        end = 16.dp,
                                        bottom = bottomInsetPadding + 16.dp,
                                    ),
                                itemContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                appColorScheme = appColorScheme,
                                onClose = onClose,
                            )
                        }
                    }

                    NovelReaderSidePanelTab.Info -> {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag(NOVEL_SIDE_PANEL_INFO_TAG),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            NovelMetadataContent(
                                novel = novel,
                                onAuthorClick = onAuthorClick,
                                onSeriesClick = onMetadataSeriesClick,
                                onTagClick = onMetadataTagClick,
                                onCaptionLinkClick = onMetadataCaptionLinkClick,
                                onCommentClick = onMetadataCommentClick,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(panelTopInsets)
                                    .padding(top = 8.dp, bottom = bottomInsetPadding),
                                translatedTitle = translatedTitle,
                                translatedCaption = translatedCaption,
                                onClose = onClose,
                                fillMaxHeightFraction = null,
                            )
                        }
                    }

                    NovelReaderSidePanelTab.Comments -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag(NOVEL_SIDE_PANEL_COMMENTS_TAG),
                        ) {
                            commentPanel?.invoke(novel.id, panelTopInsets, onClose)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 窄屏（< 840dp）下保持既有行为：目录、排版与作品信息通过 [ModalBottomSheet] 展示。
 */
@Composable
internal fun NovelReaderCompactPanelSheets(
    activePanel: NovelReaderSidePanelTab?,
    novel: Novel,
    chapters: List<NovelChapterAnchor>,
    activeChapterIndex: Int?,
    markerPage: Int?,
    tocOpenSeriesTab: Boolean,
    readerSettings: NovelReaderSettings,
    appColorScheme: ColorScheme,
    translatedTitle: String?,
    translatedCaption: String?,
    onDismiss: () -> Unit,
    onInNovelChapterClick: (NovelChapterAnchor) -> Unit,
    onSeriesChapterClick: (Long) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onJumpToMarkerPage: (Int) -> Unit,
    onSettingsChange: (NovelReaderSettings) -> Unit,
    onResetTypographyDefaults: () -> Unit,
    onMetadataSeriesClick: (Long) -> Unit,
    onMetadataTagClick: (String) -> Unit,
    onMetadataCaptionLinkClick: (String) -> Unit,
    onMetadataCommentClick: () -> Unit,
    tocSeriesContent: (@Composable (Modifier) -> Unit)? = null,
) {
    when (activePanel) {
        NovelReaderSidePanelTab.Info -> {
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                modifier = Modifier.testTag(NOVEL_COMPACT_SHEET_TAG),
                sheetState = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                ),
            ) {
                NovelMetadataContent(
                    novel = novel,
                    onAuthorClick = { authorId ->
                        onDismiss()
                        onAuthorClick(authorId)
                    },
                    onSeriesClick = { seriesId ->
                        onMetadataSeriesClick(seriesId)
                    },
                    onTagClick = { tag ->
                        onDismiss()
                        onMetadataTagClick(tag)
                    },
                    onCaptionLinkClick = { url ->
                        onDismiss()
                        onMetadataCaptionLinkClick(url)
                    },
                    onCommentClick = {
                        onDismiss()
                        onMetadataCommentClick()
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    translatedTitle = translatedTitle,
                    translatedCaption = translatedCaption,
                )
            }
        }

        NovelReaderSidePanelTab.Toc -> {
            NovelTocSheet(
                chapters = chapters,
                activeChapterIndex = activeChapterIndex,
                seriesId = novel.series.id?.takeIf { it > 0L },
                currentNovelId = novel.id,
                markerPage = markerPage,
                onDismissRequest = onDismiss,
                onInNovelChapterClick = onInNovelChapterClick,
                onSeriesChapterClick = onSeriesChapterClick,
                onAuthorClick = onAuthorClick,
                onJumpToMarkerPage = onJumpToMarkerPage,
                modifier = Modifier.testTag(NOVEL_COMPACT_SHEET_TAG),
                initialShowSeriesTab = tocOpenSeriesTab,
                seriesContent = tocSeriesContent,
            )
        }

        NovelReaderSidePanelTab.Typography -> {
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                modifier = Modifier.testTag(NOVEL_COMPACT_SHEET_TAG),
                sheetState = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                ),
            ) {
                NovelReaderAppearanceControls(
                    settings = readerSettings,
                    onSettingsChange = onSettingsChange,
                    onResetDefaults = onResetTypographyDefaults,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    appColorScheme = appColorScheme,
                )
            }
        }

        NovelReaderSidePanelTab.Comments, null -> Unit
    }
}
