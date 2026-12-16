package com.mrl.pixiv.novel.readlater

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.novel.NovelCard
import com.mrl.pixiv.common.compose.ui.novel.NovelGrid
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.repository.NovelReadLaterItem
import com.mrl.pixiv.common.repository.NovelReadLaterRepository
import com.mrl.pixiv.common.repository.NovelReadLaterState
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.novel.NovelTranslationStatus
import com.mrl.pixiv.strings.ai_translation_config_required
import com.mrl.pixiv.strings.ai_translation_failed
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.delete
import com.mrl.pixiv.strings.read_later
import com.mrl.pixiv.strings.read_later_empty
import com.mrl.pixiv.strings.read_later_queue_paused
import com.mrl.pixiv.strings.read_later_status_failed
import com.mrl.pixiv.strings.read_later_status_pending
import com.mrl.pixiv.strings.read_later_status_ready
import com.mrl.pixiv.strings.read_later_status_running
import com.mrl.pixiv.strings.retry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
fun NovelReadLaterScreen(
    modifier: Modifier = Modifier,
    repository: NovelReadLaterRepository = koinInject(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val bottomBaseline = effectiveBottomBaseline()
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(RStrings.read_later)) },
                navigationIcon = {
                    IconButton(
                        onClick = navigationManager::popBackStack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                },
            )
        },
        contentWindowInsets = pageContentWindowInsets(),
    ) { paddingValues ->
        NovelReadLaterPage(
            modifier = Modifier.pageViewportPadding(paddingValues),
            bottomContentPadding = bottomBaseline + 24.dp,
            repository = repository,
            navigationManager = navigationManager,
        )
    }
}

/** Repository-backed body shared by the standalone page and My Reading. */
@Composable
fun NovelReadLaterPage(
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    repository: NovelReadLaterRepository = koinInject(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val itemsFlow = remember(repository) { repository.observeItems() }
    val items by itemsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val queuePaused by repository.queuePaused.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    NovelReadLaterContent(
        items = items,
        bottomContentPadding = bottomContentPadding,
        modifier = modifier,
        onOpen = { item ->
            navigationManager.navigateToNovelDetailScreen(
                novelId = item.novelId,
                translationTargetLanguage = item.targetLanguage,
            )
        },
        onRetry = { item ->
            scope.launch {
                try {
                    repository.retry(item.novelId, item.targetLanguage)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: IllegalArgumentException) {
                    ToastUtil.safeShortToast(RStrings.ai_translation_config_required)
                } catch (throwable: Throwable) {
                    ToastUtil.safeShortToast(
                        RStrings.ai_translation_failed,
                        throwable.message.orEmpty(),
                    )
                }
            }
        },
        onDelete = { item ->
            scope.launch { repository.remove(item.novelId, item.targetLanguage) }
        },
        onResumeQueue = if (queuePaused && items.any { it.state == NovelReadLaterState.PENDING }) {
            repository::resumeQueue
        } else {
            null
        },
    )
}

@Composable
fun NovelReadLaterContent(
    items: List<NovelReadLaterItem>,
    onOpen: (NovelReadLaterItem) -> Unit,
    onRetry: (NovelReadLaterItem) -> Unit,
    onDelete: (NovelReadLaterItem) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    onResumeQueue: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (items.isEmpty()) {
            ContentEmptyState(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = effectiveBottomBaseline()),
                message = stringResource(RStrings.read_later_empty),
            )
        } else {
            NovelGrid(
                contentPadding = PaddingValues(
                    start = CardListSpacing.edgePadding(),
                    top = 8.dp,
                    end = CardListSpacing.edgePadding(),
                    bottom = bottomContentPadding,
                ),
                modifier = Modifier.fillMaxSize(),
                state = gridState,
            ) {
                if (onResumeQueue != null) {
                    item(key = "read_later_queue_paused", span = { GridItemSpan(maxLineSpan) }) {
                        NovelTranslationStatus(
                            centered = false,
                            onResume = onResumeQueue,
                            statusText = stringResource(RStrings.read_later_queue_paused),
                        )
                    }
                }
                items(items = items, key = { "${it.novelId}_${it.targetLanguage}" }) { item ->
                    NovelReadLaterItem(
                        item = item,
                        onOpen = { onOpen(item) },
                        onRetry = { onRetry(item) },
                        onDelete = { onDelete(item) },
                    )
                }
            }
            VerticalScrollbar(
                state = gridState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun NovelReadLaterItem(
    item: NovelReadLaterItem,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    NovelCard(
        title = item.novelTitle,
        coverUrl = item.coverUrl,
        author = item.novelAuthorName,
        tags = remember(item.novelTags) { item.novelTags.map { Tag(name = it) } },
        onClick = onOpen,
        trailingActions = {
            if (item.state == NovelReadLaterState.FAILED) {
                IconButton(
                    onClick = onRetry,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(RStrings.retry),
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(RStrings.delete),
                )
            }
        },
        metadata = {
            if (item.state != NovelReadLaterState.SAVED) {
                if (item.model.isNotBlank()) {
                    Text(
                        text = "${item.targetLanguage} · ${item.provider.name} · ${item.model}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item.state.stringResource()?.let { statusRes ->
                    Text(
                        text = stringResource(statusRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (item.state == NovelReadLaterState.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
                item.lastError?.takeIf { it.isNotBlank() }?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    )
}

private fun NovelReadLaterState.stringResource(): StringResource? = when (this) {
    NovelReadLaterState.SAVED -> null
    NovelReadLaterState.PENDING -> RStrings.read_later_status_pending
    NovelReadLaterState.RUNNING -> RStrings.read_later_status_running
    NovelReadLaterState.READY -> RStrings.read_later_status_ready
    NovelReadLaterState.FAILED -> RStrings.read_later_status_failed
}
