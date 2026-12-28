package com.mrl.pixiv.setting.download

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.strings.artwork_download_page
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.content_empty_downloads
import com.mrl.pixiv.strings.delete
import com.mrl.pixiv.strings.download_manager
import com.mrl.pixiv.strings.download_settings_title
import com.mrl.pixiv.strings.retry
import com.mrl.pixiv.strings.status_all
import com.mrl.pixiv.strings.status_completed
import com.mrl.pixiv.strings.status_failed
import com.mrl.pixiv.strings.status_running
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

internal const val DOWNLOAD_TOP_BAR_TAG = "download_top_bar"
internal const val DOWNLOAD_SETTINGS_BUTTON_TAG = "download_settings_button"
internal const val DOWNLOAD_FIXED_TAB_ROW_TAG = "download_fixed_tab_row"
internal const val DOWNLOAD_SCROLLABLE_TAB_ROW_TAG = "download_scrollable_tab_row"
internal const val DOWNLOAD_TAB_TAG_PREFIX = "download_tab_"
internal const val DOWNLOAD_ITEM_TAG_PREFIX = "download_item_"
internal const val DOWNLOAD_GROUP_PAGE_TAG_PREFIX = "download_group_page_"
internal val DownloadListMaxWidth = 720.dp

private const val GROUP_FILTER_MIN_PAGES = 7
private const val CONTENT_TYPE_SINGLE = "single"
private const val CONTENT_TYPE_GROUP_HEADER = "group_header"
private const val CONTENT_TYPE_GROUP_FILTER = "group_filter"
private const val CONTENT_TYPE_GROUP_PAGE = "group_page"

@Composable
fun DownloadScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    viewModel: DownloadViewModel = koinViewModel(),
) {
    val state = viewModel.asState()
    val groups by viewModel.currentDownloadGroups.collectAsStateWithLifecycle()

    DownloadScreenContent(
        groups = groups,
        filterStatus = state.filterStatus,
        onFilterChange = viewModel::changeFilterStatus,
        onOpenWork = { illustId -> navigationManager.navigateToSinglePictureScreen(illustId) },
        onRetryPage = viewModel::retryDownload,
        onDeletePage = viewModel::deleteDownload,
        onRetryGroup = viewModel::retryFailedInGroup,
        onDeleteGroup = viewModel::deleteWorkGroup,
        onBack = navigationManager::popBackStack,
        onSettings = navigationManager::navigateToFileNameFormatScreen,
        modifier = modifier,
    )
}

/** 下载管理完整页面内容（顶栏、筛选 Tab 与按作品聚合列表），供生产页面、测试与预览共用。 */
@Composable
internal fun DownloadScreenContent(
    groups: List<DownloadWorkGroup>?,
    filterStatus: Int,
    onFilterChange: (Int) -> Unit,
    onOpenWork: (Long) -> Unit,
    onRetryPage: (DownloadEntity) -> Unit,
    onDeletePage: (DownloadEntity) -> Unit,
    onRetryGroup: (Long) -> Unit,
    onDeleteGroup: (Long) -> Unit,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    isSettingsActive: Boolean = currentPaneLayoutInfo().activeDetailRoot == Destination.FileNameFormat,
    initialExpandedIllustIds: Set<Long> = emptySet(),
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            DownloadTopAppBar(
                onBack = onBack,
                onSettings = onSettings,
                isSettingsActive = isSettingsActive,
            )
        },
    ) { padding ->
        DownloadContent(
            groups = groups,
            filterStatus = filterStatus,
            onFilterChange = onFilterChange,
            onOpenWork = onOpenWork,
            onRetryPage = onRetryPage,
            onDeletePage = onDeletePage,
            onRetryGroup = onRetryGroup,
            onDeleteGroup = onDeleteGroup,
            contentPadding = padding,
            initialExpandedIllustIds = initialExpandedIllustIds,
        )
    }
}

@Composable
internal fun DownloadContent(
    groups: List<DownloadWorkGroup>?,
    filterStatus: Int,
    onFilterChange: (Int) -> Unit,
    onOpenWork: (Long) -> Unit,
    onRetryPage: (DownloadEntity) -> Unit,
    onDeletePage: (DownloadEntity) -> Unit,
    onRetryGroup: (Long) -> Unit,
    onDeleteGroup: (Long) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    initialExpandedIllustIds: Set<Long> = emptySet(),
) {
    val tabs = remember {
        listOf(
            DownloadState.FILTER_ALL to RStrings.status_all,
            DownloadStatus.SUCCESS.value to RStrings.status_completed,
            DownloadStatus.FAILED.value to RStrings.status_failed,
            DownloadStatus.RUNNING.value to RStrings.status_running,
        )
    }

    var expandedIllustIds by rememberSaveable { mutableStateOf(initialExpandedIllustIds.toList()) }
    var failedOnlyIllustIds by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var pendingDeleteGroup by remember { mutableStateOf<DownloadWorkGroup?>(null) }

    // 清理已删除或退化为单条记录的展开/筛选状态。
    LaunchedEffect(groups) {
        if (groups == null) return@LaunchedEffect
        val multiPageIds = groups.asSequence()
            .filter { it.items.size > 1 }
            .map { it.illustId }
            .toSet()
        if (expandedIllustIds.any { it !in multiPageIds }) {
            expandedIllustIds = expandedIllustIds.filter { it in multiPageIds }
        }
        val filterableIds = groups.asSequence()
            .filter { it.items.size > 1 && it.failedCount > 0 }
            .map { it.illustId }
            .toSet()
        if (failedOnlyIllustIds.any { it !in filterableIds }) {
            failedOnlyIllustIds = failedOnlyIllustIds.filter { it in filterableIds }
        }
    }

    val paneInfo = currentPaneLayoutInfo()
    val groupGap = if (paneInfo.sizeClass.isWidthAtLeastMedium) 16.dp else 8.dp
    val layoutDirection = LocalLayoutDirection.current
    val bottomPadding = contentPadding.calculateBottomPadding()
    val listState = rememberLazyListState()
    val expandedSet = remember(expandedIllustIds) { expandedIllustIds.toSet() }
    val failedOnlySet = remember(failedOnlyIllustIds) { failedOnlyIllustIds.toSet() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                top = contentPadding.calculateTopPadding(),
                start = contentPadding.calculateStartPadding(layoutDirection),
                end = contentPadding.calculateEndPadding(layoutDirection),
            ),
    ) {
        val selectedIndex = tabs.indexOfFirst { it.first == filterStatus }.coerceAtLeast(0)
        DownloadFilterTabs(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = onFilterChange,
        )

        when {
            groups == null -> ContentLoadingState(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = bottomPadding),
            )

            groups.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = bottomPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    ContentEmptyState(
                        message = stringResource(RStrings.content_empty_downloads),
                        icon = Icons.Rounded.Download,
                    )
                }
            }

            else -> Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = 16.dp,
                        end = 16.dp,
                        bottom = 16.dp + bottomPadding,
                    ),
                ) {
                    groups.forEachIndexed { groupIndex, group ->
                        val topSpacing = if (groupIndex == 0) 0.dp else groupGap
                        if (group.items.size == 1) {
                            val single = group.items.first()
                            item(
                                key = "single_${single.illustId}_${single.index}",
                                contentType = CONTENT_TYPE_SINGLE,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .animateItem(
                                            fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                            placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                            fadeOutSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                        )
                                        .padding(top = topSpacing)
                                        .centeredColumnWidth(DownloadListMaxWidth),
                                ) {
                                    DownloadItem(
                                        item = single,
                                        onClick = { onOpenWork(single.illustId) },
                                        onRetry = { onRetryPage(single) },
                                        onDelete = { onDeletePage(single) },
                                        modifier = Modifier.testTag("$DOWNLOAD_ITEM_TAG_PREFIX$groupIndex"),
                                    )
                                }
                            }
                        } else {
                            val isExpanded = group.illustId in expandedSet
                            val hasMixedResults = group.failedCount > 0 && group.completedCount > 0
                            val showFilterRow = isExpanded && (
                                (hasMixedResults && group.items.size >= GROUP_FILTER_MIN_PAGES) ||
                                    (group.illustId in failedOnlySet && group.failedCount > 0)
                                )
                            val failedOnly = showFilterRow && group.illustId in failedOnlySet
                            val visiblePages = if (!isExpanded) {
                                emptyList()
                            } else if (failedOnly) {
                                group.items.filter { it.status == DownloadStatus.FAILED.value }
                            } else {
                                group.items
                            }
                            val segmentCount = if (isExpanded) {
                                1 + (if (showFilterRow) 1 else 0) + visiblePages.size
                            } else {
                                1
                            }

                            item(
                                key = "group_${group.illustId}",
                                contentType = CONTENT_TYPE_GROUP_HEADER,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .animateItem(
                                            fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                            placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                            fadeOutSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                        )
                                        .padding(top = topSpacing)
                                        .centeredColumnWidth(DownloadListMaxWidth),
                                ) {
                                    DownloadWorkGroupHeader(
                                        group = group,
                                        expanded = isExpanded,
                                        onToggleExpand = {
                                            if (isExpanded) {
                                                expandedIllustIds = expandedIllustIds - group.illustId
                                            } else {
                                                expandedIllustIds = expandedIllustIds + group.illustId
                                                // 在「失败」Tab 下展开大页数部分失败作品时，默认聚焦失败页并始终展示切回「全部页」的筛选项。
                                                if (
                                                    filterStatus == DownloadStatus.FAILED.value &&
                                                    hasMixedResults &&
                                                    group.items.size >= GROUP_FILTER_MIN_PAGES &&
                                                    group.illustId !in failedOnlySet
                                                ) {
                                                    failedOnlyIllustIds = failedOnlyIllustIds + group.illustId
                                                }
                                            }
                                        },
                                        onOpenWork = { onOpenWork(group.illustId) },
                                        onRetryFailed = { onRetryGroup(group.illustId) },
                                        onRequestDeleteGroup = { pendingDeleteGroup = group },
                                        modifier = Modifier.testTag("$DOWNLOAD_ITEM_TAG_PREFIX$groupIndex"),
                                        segmentCount = segmentCount,
                                    )
                                }
                            }

                            if (showFilterRow) {
                                item(
                                    key = "filter_${group.illustId}",
                                    contentType = CONTENT_TYPE_GROUP_FILTER,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .animateItem(
                                                fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                                placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                                fadeOutSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                            )
                                            .padding(top = ListItemDefaults.SegmentedGap)
                                            .centeredColumnWidth(DownloadListMaxWidth),
                                    ) {
                                        DownloadGroupPageFilterRow(
                                            failedCount = group.failedCount,
                                            failedOnly = failedOnly,
                                            onFailedOnlyChange = { onlyFailed ->
                                                failedOnlyIllustIds = if (onlyFailed) {
                                                    (failedOnlyIllustIds + group.illustId).distinct()
                                                } else {
                                                    failedOnlyIllustIds - group.illustId
                                                }
                                            },
                                            segmentIndex = 1,
                                            segmentCount = segmentCount,
                                        )
                                    }
                                }
                            }

                            if (isExpanded) {
                                val pageStartSegmentIndex = if (showFilterRow) 2 else 1
                                visiblePages.forEachIndexed { pagePos, pageItem ->
                                    item(
                                        key = "page_${pageItem.illustId}_${pageItem.index}",
                                        contentType = CONTENT_TYPE_GROUP_PAGE,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .animateItem(
                                                    fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                                    placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                                    fadeOutSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                                )
                                                .padding(top = ListItemDefaults.SegmentedGap)
                                                .centeredColumnWidth(DownloadListMaxWidth),
                                        ) {
                                            DownloadGroupPageRow(
                                                item = pageItem,
                                                segmentIndex = pageStartSegmentIndex + pagePos,
                                                segmentCount = segmentCount,
                                                onRetry = { onRetryPage(pageItem) },
                                                onDelete = { onDeletePage(pageItem) },
                                                modifier = Modifier.testTag(
                                                    "$DOWNLOAD_GROUP_PAGE_TAG_PREFIX${pageItem.illustId}_${pageItem.index}",
                                                ),
                                            )
                                        }
                                    }
                                }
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

    pendingDeleteGroup?.let { target ->
        DeleteDownloadGroupDialog(
            group = target,
            onConfirm = {
                pendingDeleteGroup = null
                expandedIllustIds = expandedIllustIds - target.illustId
                failedOnlyIllustIds = failedOnlyIllustIds - target.illustId
                onDeleteGroup(target.illustId)
            },
            onDismissRequest = { pendingDeleteGroup = null },
        )
    }
}

/**
 * 下载状态筛选 Tab 栏：
 * - 当前窗格 < 600dp 时保持等分全宽 [PrimaryTabRow]；
 * - 当前窗格 >= 600dp 时在贯通全宽的分隔线容器内，使用居中限宽 720dp（含 16dp 水平边距）的
 *   自然宽度 [PrimaryScrollableTabRow]，与下方居中下载卡片保持左缘同轴对齐。
 */
@Composable
private fun DownloadFilterTabs(
    tabs: List<Pair<Int, StringResource>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val paneInfo = currentPaneLayoutInfo()
    val tabContent: @Composable () -> Unit = {
        tabs.forEachIndexed { index, [status, titleRes] ->
            Tab(
                selected = selectedIndex == index,
                onClick = { onSelect(status) },
                modifier = Modifier.testTag("$DOWNLOAD_TAB_TAG_PREFIX$index"),
                text = { Text(stringResource(titleRes)) },
            )
        }
    }
    if (paneInfo.sizeClass.isWidthAtLeastMedium) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = TabRowDefaults.primaryContainerColor,
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(modifier = Modifier.align(Alignment.BottomCenter))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PrimaryScrollableTabRow(
                        selectedTabIndex = selectedIndex,
                        modifier = Modifier
                            .widthIn(max = DownloadListMaxWidth)
                            .fillMaxWidth()
                            .testTag(DOWNLOAD_SCROLLABLE_TAB_ROW_TAG),
                        containerColor = Color.Transparent,
                        edgePadding = 0.dp,
                        minTabWidth = 48.dp,
                        divider = {},
                        tabs = tabContent,
                    )
                }
            }
        }
    } else {
        PrimaryTabRow(
            selectedTabIndex = selectedIndex,
            modifier = modifier
                .fillMaxWidth()
                .testTag(DOWNLOAD_FIXED_TAB_ROW_TAG),
            tabs = tabContent,
        )
    }
}

@Composable
fun DownloadItem(
    item: DownloadEntity,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int = 0,
    count: Int = 1,
) {
    SegmentedListItem(
        onClick = rememberThrottleClick(onClick = onClick),
        modifier = modifier.fillMaxWidth(),
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = settingSegmentColors(),
        contentPadding = PaddingValues(0.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // 前景行决定卡片自然高度，避免 IntrinsicSize.Min 被 AsyncImage 解码位图高度撑爆。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp)
                    .padding(start = 80.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.userName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.index > 0) {
                        // 仅单独下载某作品非首张页时仍展示实际页码，不误作单页作品省略。
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            MetaPill(
                                text = stringResource(RStrings.artwork_download_page, item.index + 1),
                                containerColor = MaterialTheme.colorScheme.groupInset,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                tabular = true,
                            )
                            DownloadItemStatus(item = item)
                        }
                    } else {
                        DownloadItemStatus(item = item)
                    }
                }
                Row(
                    modifier = Modifier.padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.status == DownloadStatus.FAILED.value) {
                        IconButton(onClick = onRetry, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(RStrings.retry),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = onDelete, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = stringResource(RStrings.delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 左侧封面贴合卡片实测高度，不参与整行高度测量。
            Box(modifier = Modifier.matchParentSize()) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(80.dp)
                        .fillMaxHeight(),
                    placeholder = ColorPainter(MaterialTheme.colorScheme.groupInset),
                    error = ColorPainter(MaterialTheme.colorScheme.groupInset),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

@Composable
internal fun DownloadItemStatus(
    item: DownloadEntity,
    modifier: Modifier = Modifier,
) {
    if (item.status == DownloadStatus.RUNNING.value || item.status == DownloadStatus.PENDING.value) {
        LinearWavyProgressIndicator(
            progress = { item.progress },
            modifier = modifier.fillMaxWidth(),
        )
    } else {
        val [icon, label, tint] = when (item.status) {
            DownloadStatus.SUCCESS.value ->
                Triple(Icons.Rounded.CheckCircle, RStrings.status_completed, MaterialTheme.colorScheme.primary)
            DownloadStatus.FAILED.value ->
                Triple(Icons.Rounded.Error, RStrings.status_failed, MaterialTheme.colorScheme.error)
            else ->
                Triple(Icons.Rounded.CheckCircle, RStrings.status_running, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = tint,
            )
            Text(
                text = stringResource(label),
                color = tint,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun DownloadTopAppBar(
    onBack: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    isSettingsActive: Boolean = currentPaneLayoutInfo().activeDetailRoot == Destination.FileNameFormat,
) {
    TopAppBar(
        title = { Text(stringResource(RStrings.download_manager)) },
        modifier = modifier.testTag(DOWNLOAD_TOP_BAR_TAG),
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
        actions = {
            if (isSettingsActive) {
                FilledTonalIconButton(
                    onClick = onSettings,
                    modifier = Modifier
                        .testTag(DOWNLOAD_SETTINGS_BUTTON_TAG)
                        .semantics { selected = true },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(RStrings.download_settings_title),
                    )
                }
            } else {
                IconButton(
                    onClick = onSettings,
                    modifier = Modifier
                        .testTag(DOWNLOAD_SETTINGS_BUTTON_TAG)
                        .semantics { selected = false },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(RStrings.download_settings_title),
                    )
                }
            }
        },
    )
}
