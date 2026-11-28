package com.mrl.pixiv.setting.download

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.theme.cardContainer
import com.mrl.pixiv.common.compose.theme.cardInset
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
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
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun DownloadScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    viewModel: DownloadViewModel = koinViewModel(),
) {
    val state = viewModel.asState()
    val downloads by viewModel.currentDownloads.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = {
            DownloadTopAppBar(
                onBack = navigationManager::popBackStack,
                onSettings = navigationManager::navigateToFileNameFormatScreen,
            )
        },
    ) { padding ->
        DownloadContent(
            downloads = downloads,
            filterStatus = state.filterStatus,
            onFilterChange = viewModel::changeFilterStatus,
            onOpen = { navigationManager.navigateToSinglePictureScreen(it.illustId) },
            onRetry = viewModel::retryDownload,
            onDelete = viewModel::deleteDownload,
            modifier = Modifier.padding(padding),
        )
    }
}

@Composable
internal fun DownloadContent(
    downloads: List<DownloadEntity>?,
    filterStatus: Int,
    onFilterChange: (Int) -> Unit,
    onOpen: (DownloadEntity) -> Unit,
    onRetry: (DownloadEntity) -> Unit,
    onDelete: (DownloadEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = remember {
        listOf(
            DownloadState.FILTER_ALL to RStrings.status_all,
            DownloadStatus.SUCCESS.value to RStrings.status_completed,
            DownloadStatus.FAILED.value to RStrings.status_failed,
            DownloadStatus.RUNNING.value to RStrings.status_running,
        )
    }

    Column(modifier = modifier) {
        val selectedIndex = tabs.indexOfFirst { it.first == filterStatus }.coerceAtLeast(0)
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedIndex,
            edgePadding = 0.dp,
        ) {
            tabs.forEachIndexed { index, (status, titleRes) ->
                Tab(
                    selected = selectedIndex == index,
                    onClick = { onFilterChange(status) },
                    text = { Text(stringResource(titleRes)) },
                )
            }
        }

        when {
            downloads == null -> ContentLoadingState(modifier = Modifier.weight(1f))
            downloads.isEmpty() -> {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ContentEmptyState(
                        message = stringResource(RStrings.content_empty_downloads),
                        icon = Icons.Rounded.Download,
                    )
                }
            }

            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = downloads, key = { "${it.illustId}_${it.index}" }) { item ->
                    DownloadItem(
                        item = item,
                        onClick = { onOpen(item) },
                        onRetry = { onRetry(item) },
                        onDelete = { onDelete(item) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
fun DownloadItem(
    item: DownloadEntity,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = rememberThrottleClick(onClick = onClick),
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.cardContainer,
        shadowElevation = 1.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.size(100.dp),
                placeholder = ColorPainter(MaterialTheme.colorScheme.cardInset),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(8.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1
                )
                Text(
                    text = item.userName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (item.status == DownloadStatus.RUNNING.value ||
                    item.status == DownloadStatus.PENDING.value
                ) {
                    LinearWavyProgressIndicator(
                        progress = { item.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val (icon, tint) = when (item.status) {
                            DownloadStatus.SUCCESS.value -> Icons.Rounded.CheckCircle to MaterialTheme.colorScheme.primary
                            DownloadStatus.FAILED.value -> Icons.Rounded.Error to MaterialTheme.colorScheme.error
                            else -> Icons.Rounded.CheckCircle to MaterialTheme.colorScheme.onSurface
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                when (item.status) {
                                    DownloadStatus.SUCCESS.value -> RStrings.status_completed
                                    DownloadStatus.FAILED.value -> RStrings.status_failed
                                    else -> RStrings.status_running
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = tint
                        )
                    }
                }
            }
            Column {
                if (item.status == DownloadStatus.FAILED.value) {
                    IconButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(RStrings.retry)
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(RStrings.delete)
                    )
                }
            }
        }
    }
}

@Composable
internal fun DownloadTopAppBar(onBack: () -> Unit, onSettings: () -> Unit) {
    TopAppBar(
        title = { Text(stringResource(RStrings.download_manager)) },
        navigationIcon = {
            IconButton(
                onClick = onBack,
                shapes = IconButtonDefaults.shapes()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(RStrings.back),
                )
            }
        },
        actions = {
            IconButton(
                onClick = onSettings,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.Settings, stringResource(RStrings.download_settings_title))
            }
        },
    )
}
