package com.mrl.pixiv.common.compose.ui.illust

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.mrl.pixiv.common.compose.layout.LocalPaneKeyEventsEnabled
import com.mrl.pixiv.common.compose.layout.PageFabBottomSpacing
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.coroutine.ProcessLifecycleScope
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.repository.BatchDownloadEnqueueResult
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.DownloadManager
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.strings.artwork_download_clear_selection
import com.mrl.pixiv.strings.batch_download_confirm_message
import com.mrl.pixiv.strings.batch_download_confirm_message_large
import com.mrl.pixiv.strings.batch_download_confirm_title
import com.mrl.pixiv.strings.batch_download_enqueueing
import com.mrl.pixiv.strings.batch_download_skip_ugoira
import com.mrl.pixiv.strings.batch_download_start
import com.mrl.pixiv.strings.batch_download_summary_enqueued
import com.mrl.pixiv.strings.batch_download_summary_failed
import com.mrl.pixiv.strings.batch_download_summary_join
import com.mrl.pixiv.strings.batch_download_summary_none
import com.mrl.pixiv.strings.batch_download_summary_skipped
import com.mrl.pixiv.strings.batch_select_exit
import com.mrl.pixiv.strings.batch_select_image_count
import com.mrl.pixiv.strings.batch_select_work_count
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.download
import com.mrl.pixiv.strings.download_failed
import com.mrl.pixiv.strings.select_all
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

const val BATCH_DOWNLOAD_CONFIRM_THRESHOLD = 50
const val BATCH_DOWNLOAD_LARGE_THRESHOLD = 500
private const val BATCH_DOWNLOAD_PROGRESS_TOAST_THRESHOLD = 10

const val ILLUSTRATION_BATCH_TOOLBAR_TAG = "illust_batch_toolbar"

/**
 * 全局插画多选宿主：
 * - 持有 [IllustBatchSelectionController]，在 [scopeKey] 变化时自动退出多选；
 * - 不在顶层向整棵子树提供 [LocalIllustBatchSelectionController]，由调用方仅在插画网格分支使用
 *   [ProvideIllustBatchSelection] 注入，避免误伤用户 3 图预览卡与小说页；
 * - 统一管理返回拦截、桌面 `Ctrl/Cmd + A`、悬浮批量下载条与超阈值确认弹窗；
 * - [onEnqueueBatch] 仅在授权通过后调用 `takeSnapshot()` 并返回 `true`，宿主收到 `true` 再 `exit()`，
 *   授权被拒返回 `false` 时保留当前选中态。
 */
@Composable
fun IllustBatchSelectionHost(
    scopeKey: Any,
    modifier: Modifier = Modifier,
    controller: IllustBatchSelectionController = rememberDefaultIllustBatchSelectionController(),
    showOverlayToolbar: Boolean = true,
    onEnqueueBatch: (suspend (takeSnapshot: () -> List<Illust>, skipUgoira: Boolean) -> Boolean)? = null,
    content: @Composable (
        controller: IllustBatchSelectionController,
        selectionActive: Boolean,
        toolbarOverlayHeight: Dp,
        onRequestDownload: () -> Unit,
    ) -> Unit,
) {
    val isInspectionMode = LocalInspectionMode.current
    val downloadManager: DownloadManager? = if (onEnqueueBatch == null && !isInspectionMode) {
        koinInject()
    } else {
        null
    }
    val submitScope = rememberCoroutineScope()
    // 弹窗显示态与 controller 生命周期绑定，避免配置变更重建后失去选中集合却残留弹窗标志。
    var showConfirmDialog by remember(controller) { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var measuredToolbarHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    // scopeKey 变化时自动退出多选与关闭确认弹窗，跳过首次组合。
    var lastScopeKey by remember { mutableStateOf(scopeKey) }
    LaunchedEffect(scopeKey) {
        if (lastScopeKey != scopeKey) {
            lastScopeKey = scopeKey
            showConfirmDialog = false
            controller.exit()
        }
    }

    // 仅当前获得焦点/输入归属的活跃窗格响应返回退出多选，且确认弹窗优先消费返回键。
    val paneKeyEventsEnabled = LocalPaneKeyEventsEnabled.current
    val canHandleBack = controller.isActive && !showConfirmDialog && paneKeyEventsEnabled
    if (LocalNavigationEventDispatcherOwner.current != null) {
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = canHandleBack,
            onBackCompleted = {
                showConfirmDialog = false
                controller.exit()
            },
        )
    }

    // 桌面端在多选激活且无确认弹窗时支持 Ctrl/Cmd + A 全选当前已加载可选作品（不重复监听 Esc）。
    if (!isInspectionMode && controller.isActive && !showConfirmDialog) {
        KeyEventListener { event ->
            if (
                event.type == KeyEventType.KeyDown &&
                event.key == Key.A &&
                (event.isCtrlPressed || event.isMetaPressed)
            ) {
                controller.selectAll()
            }
        }
    }

    val executeSubmit: (Boolean) -> Unit = { skipUgoira ->
        if (!isSubmitting) {
            submitScope.launch {
                isSubmitting = true
                try {
                    val accepted = if (onEnqueueBatch != null) {
                        onEnqueueBatch({ controller.snapshotForSubmit(skipUgoira) }, skipUgoira)
                    } else if (downloadManager != null) {
                        submitBatchDownloadToManager(
                            downloadManager = downloadManager,
                            takeSnapshot = { controller.snapshotForSubmit(skipUgoira) },
                            skipUgoira = skipUgoira,
                        )
                    } else {
                        true
                    }
                    if (accepted) {
                        showConfirmDialog = false
                        controller.exit()
                    }
                } finally {
                    isSubmitting = false
                }
            }
        }
    }

    val onRequestDownload: () -> Unit = {
        val summary = controller.summary
        if (summary.selectedWorkCount > 0 && !isSubmitting) {
            if (summary.totalOutputCount > BATCH_DOWNLOAD_CONFIRM_THRESHOLD) {
                showConfirmDialog = true
            } else {
                executeSubmit(false)
            }
        }
    }

    val effectiveOverlayHeight = if (showOverlayToolbar && controller.isActive && measuredToolbarHeight > 0.dp) {
        measuredToolbarHeight + PageFabBottomSpacing
    } else {
        0.dp
    }

    Box(modifier = modifier.fillMaxSize()) {
        content(controller, controller.isActive, effectiveOverlayHeight, onRequestDownload)

        if (showOverlayToolbar) {
            val bottomBaseline = effectiveBottomBaseline()
            AnimatedVisibility(
                visible = controller.isActive,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomBaseline + PageFabBottomSpacing)
                    .onSizeChanged { size ->
                        measuredToolbarHeight = with(density) { size.height.toDp() }
                    },
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                    slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 },
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                    slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it / 2 },
            ) {
                IllustBatchActionToolbar(
                    controller = controller,
                    onRequestDownload = onRequestDownload,
                    enabled = !isSubmitting,
                )
            }
        }
    }

    if (showConfirmDialog && controller.isActive) {
        BatchDownloadConfirmDialog(
            summary = controller.summary,
            onConfirm = { skipUgoira -> executeSubmit(skipUgoira) },
            onDismissRequest = { showConfirmDialog = false },
        )
    }
}

@Composable
fun rememberDefaultIllustBatchSelectionController(): IllustBatchSelectionController {
    val isInspectionMode = LocalInspectionMode.current
    return remember(isInspectionMode) {
        if (isInspectionMode) {
            IllustBatchSelectionController(isBlocked = { false })
        } else {
            IllustBatchSelectionController(
                isBlocked = { illust ->
                    BlockingRepositoryV2.isIllustOrUserBlocked(illust.id, illust.user.id)
                },
            )
        }
    }
}

/** 底部悬浮批量下载工具条，基于 Material 3 Expressive [HorizontalFloatingToolbar] 默认样式。 */
@Composable
fun IllustBatchActionToolbar(
    controller: IllustBatchSelectionController,
    onRequestDownload: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val summary = controller.summary
    val allSelected = controller.allSelectableSelected
    val exitLabel = stringResource(RStrings.batch_select_exit)
    val selectAllLabel = stringResource(
        if (allSelected) RStrings.artwork_download_clear_selection else RStrings.select_all,
    )
    val downloadLabel = stringResource(RStrings.download)
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val compactToolbar = maxWidth < 360.dp || density.fontScale >= 1.3f
        val maxLabelWidth = (maxWidth - 192.dp).coerceAtLeast(72.dp)
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier
                .padding(horizontal = if (compactToolbar) 8.dp else 16.dp)
                .testTag(ILLUSTRATION_BATCH_TOOLBAR_TAG),
            floatingActionButton = {
                BatchToolbarTooltip(label = downloadLabel) {
                    FilledIconButton(
                        onClick = onRequestDownload,
                        enabled = enabled && summary.selectedWorkCount > 0,
                        shapes = IconButtonDefaults.shapes(),
                        // 按钮悬浮在作品图上方，禁用态用不透明 surfaceContainerHigh 保持边界与图标辨识度。
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = downloadLabel,
                        )
                    }
                }
            },
        ) {
            BatchToolbarTooltip(label = exitLabel) {
                IconButton(
                    onClick = controller::exit,
                    enabled = enabled,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = exitLabel,
                    )
                }
            }
            if (compactToolbar) {
                Column(
                    modifier = Modifier
                        .widthIn(max = maxLabelWidth)
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(RStrings.batch_select_work_count, summary.selectedWorkCount),
                        style = MaterialTheme.typography.labelMedium.tabularNumbers,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (summary.totalOutputCount > 0) {
                        Text(
                            text = stringResource(RStrings.batch_select_image_count, summary.totalOutputCount),
                            style = MaterialTheme.typography.labelSmall.tabularNumbers,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.width(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(RStrings.batch_select_work_count, summary.selectedWorkCount),
                        style = MaterialTheme.typography.labelLarge.tabularNumbers,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    if (summary.totalOutputCount > 0) {
                        MetaPill(
                            text = stringResource(RStrings.batch_select_image_count, summary.totalOutputCount),
                            containerColor = MaterialTheme.colorScheme.groupInset,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            tabular = true,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            BatchToolbarTooltip(label = selectAllLabel) {
                IconButton(
                    onClick = {
                        if (allSelected) {
                            controller.clearSelection()
                        } else {
                            controller.selectAll()
                        }
                    },
                    enabled = enabled,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = if (allSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                        contentDescription = selectAllLabel,
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchToolbarTooltip(
    label: String,
    content: @Composable () -> Unit,
) {
    val state = rememberTooltipState()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(text = label) } },
        state = state,
        content = content,
    )
}

/** 超过阈值时的批量下载确认弹窗，选中含动图时提供「跳过动图」复选框并实时联动计数。 */
@Composable
internal fun BatchDownloadConfirmDialog(
    summary: IllustBatchDownloadSummary,
    onConfirm: (skipUgoira: Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var skipUgoira by rememberSaveable(summary.ugoiraCount) { mutableStateOf(false) }
    val effectiveSkipUgoira = skipUgoira && summary.ugoiraCount > 0
    val workCount = summary.effectiveWorkCount(effectiveSkipUgoira)
    val outputCount = summary.effectiveOutputCount(effectiveSkipUgoira)
    val messageRes = if (outputCount > BATCH_DOWNLOAD_LARGE_THRESHOLD) {
        RStrings.batch_download_confirm_message_large
    } else {
        RStrings.batch_download_confirm_message
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        title = { Text(text = stringResource(RStrings.batch_download_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = stringResource(messageRes, workCount, outputCount))
                if (summary.ugoiraCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = skipUgoira,
                                role = Role.Checkbox,
                                onValueChange = { skipUgoira = it },
                            )
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = skipUgoira,
                            onCheckedChange = null,
                        )
                        Text(
                            text = stringResource(RStrings.batch_download_skip_ugoira, summary.ugoiraCount),
                            style = MaterialTheme.typography.bodyMedium.tabularNumbers,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(effectiveSkipUgoira) },
                enabled = outputCount > 0,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(text = stringResource(RStrings.batch_download_start))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(text = stringResource(RStrings.cancel))
            }
        },
    )
}

/**
 * 前台执行单次权限预检；授权通过后冻结快照并交由进程作用域在后台入队，
 * 入队结束后通过单次全局 Toast 汇总结果。
 */
private suspend fun submitBatchDownloadToManager(
    downloadManager: DownloadManager,
    takeSnapshot: () -> List<Illust>,
    skipUgoira: Boolean,
): Boolean {
    if (!downloadManager.prepareBatchDownload()) {
        return false
    }
    val snapshot = takeSnapshot()
    if (snapshot.isEmpty()) {
        return true
    }
    val estimatedFiles = snapshot.sumOf { it.estimatedDownloadFileCount() }
    if (estimatedFiles >= BATCH_DOWNLOAD_PROGRESS_TOAST_THRESHOLD) {
        ToastUtil.safeShortToast(RStrings.batch_download_enqueueing)
    }
    ProcessLifecycleScope.launch(Dispatchers.IO) {
        try {
            val result = downloadManager.enqueueIllustsPrepared(
                illusts = snapshot,
                skipUgoira = skipUgoira,
            )
            if (!result.permissionDenied) {
                showBatchDownloadSummaryToast(result)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            ToastUtil.safeShortToast(RStrings.download_failed)
        }
    }
    return true
}

private fun showBatchDownloadSummaryToast(result: BatchDownloadEnqueueResult) {
    when {
        result.enqueuedCount == 0 && result.skippedAlreadyDownloadedCount > 0 && result.failedCount == 0 -> {
            ToastUtil.safeShortToast(RStrings.batch_download_summary_none)
        }

        result.enqueuedCount == 0 && result.skippedAlreadyDownloadedCount == 0 && result.failedCount > 0 -> {
            ToastUtil.safeShortToast(RStrings.download_failed)
        }

        else -> {
            val parts = buildList {
                if (result.enqueuedCount > 0) {
                    add(AppUtil.getString(RStrings.batch_download_summary_enqueued, result.enqueuedCount))
                }
                if (result.skippedAlreadyDownloadedCount > 0) {
                    add(
                        AppUtil.getString(
                            RStrings.batch_download_summary_skipped,
                            result.skippedAlreadyDownloadedCount,
                        ),
                    )
                }
                if (result.failedCount > 0) {
                    add(AppUtil.getString(RStrings.batch_download_summary_failed, result.failedCount))
                }
            }
            if (parts.isEmpty()) return
            val combined = parts.reduce { acc, next ->
                AppUtil.getString(RStrings.batch_download_summary_join, acc, next)
            }
            ToastUtil.safeShortToast(message = combined)
        }
    }
}
